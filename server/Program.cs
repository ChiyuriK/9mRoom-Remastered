using System.Net.WebSockets;
using System.Reflection;
using System.Security.Cryptography;
using NineMRoom.Server;

var serverVersion = Assembly.GetExecutingAssembly().GetName().Version?.ToString(3) ?? "2.0.0";

var builder = WebApplication.CreateBuilder(args);
builder.Logging.ClearProviders();
builder.Logging.AddSimpleConsole(options =>
{
    options.SingleLine = true;
    options.TimestampFormat = "HH:mm:ss ";
});

var app = builder.Build();
var databasePath = Environment.GetEnvironmentVariable("NINEMROOM_DB");
if (string.IsNullOrWhiteSpace(databasePath))
{
    databasePath = Path.Combine(app.Environment.ContentRootPath, "data", "9mroom.db");
}

var database = new ServerDatabase(databasePath);
var syncStore = new SyncStore(databasePath);

var reconnectGraceMs = ReadEnvLong("NINEMROOM_RECONNECT_GRACE_MS", 120_000L, min: 1_000L);
var lockGraceMs = ReadEnvLong("NINEMROOM_LOCK_GRACE_MS", 15 * 60_000L, min: reconnectGraceMs);
var friendRoomIpLimit = (int)ReadEnvLong("NINEMROOM_FRIEND_ROOM_IP_LIMIT", 3L, min: 1L);
var friendRoomMaxTotal = (int)ReadEnvLong("NINEMROOM_FRIEND_ROOM_MAX_TOTAL", 500L, min: 10L);
var friendRoomInactiveDays = (int)ReadEnvLong("NINEMROOM_FRIEND_ROOM_INACTIVE_DAYS", 7L, min: 1L);

var registry = new RoomRegistry(
    reconnectGraceMs,
    message => app.Logger.LogInformation("{Event}", message),
    lockGraceMs);
var friendRoomLimiter = new FriendRoomLimiter(friendRoomIpLimit, friendRoomMaxTotal);

app.Logger.LogInformation(
    "version={Version} database={Path} reconnectGraceMs={Grace} lockGraceMs={LockGrace}",
    serverVersion,
    databasePath,
    reconnectGraceMs,
    lockGraceMs);

if (!database.HasAdmins())
{
    var username = Environment.GetEnvironmentVariable("NINEMROOM_ADMIN_USER");
    if (string.IsNullOrWhiteSpace(username))
    {
        username = "admin";
    }

    var password = Environment.GetEnvironmentVariable("NINEMROOM_ADMIN_PASSWORD");
    var generated = string.IsNullOrWhiteSpace(password);
    if (generated)
    {
        password = Convert.ToHexString(RandomNumberGenerator.GetBytes(9)).ToLowerInvariant();
    }

    database.CreateAdmin(username, password!, isSuper: true);
    if (generated)
    {
        app.Logger.LogWarning(
            "首次启动，已创建管理员 {User}，密码 {Password}；请登录 /admin 后妥善保存",
            username,
            password);
    }
    else
    {
        app.Logger.LogInformation("首次启动，已创建管理员 {User}", username);
    }
}

app.UseWebSockets(new WebSocketOptions { KeepAliveInterval = TimeSpan.FromSeconds(20) });
app.UseStaticFiles();

var debugIndex = Path.Combine(
    app.Environment.WebRootPath ?? Path.Combine(app.Environment.ContentRootPath, "wwwroot"),
    "debug",
    "index.html");
app.MapGet("/debug", () => Results.File(debugIndex, "text/html; charset=utf-8"));

app.MapRoomEndpoints(database, registry, friendRoomLimiter, serverVersion, friendRoomInactiveDays);
app.MapSyncEndpoints(syncStore, registry);
app.MapAdminEndpoints(database, syncStore, registry, friendRoomInactiveDays, friendRoomIpLimit, friendRoomMaxTotal);

app.Map("/v1/ws", async context =>
{
    if (!context.WebSockets.IsWebSocketRequest)
    {
        context.Response.StatusCode = StatusCodes.Status400BadRequest;
        await context.Response.WriteAsync("websocket required");
        return;
    }

    var query = context.Request.Query;
    var room = Clean(query["room"], "demo").ToLowerInvariant();
    var name = Clean(query["name"], "匿名");
    var clientId = Clean(query["client"], string.Empty);
    var device = Clean(query["device"], "windows");
    var role = Clean(query["role"], "member");

    if (database.GetRoom(room) is null)
    {
        context.Response.StatusCode = StatusCodes.Status404NotFound;
        await context.Response.WriteAsync("room_not_found");
        return;
    }

    using var socket = await context.WebSockets.AcceptWebSocketAsync();
    var result = registry.Connect(room, name, device, role, socket, clientId);
    var member = result.Member;
    var connectionId = member.ConnectionId;
    database.TouchRoom(room);

    if (result.ExpiredMember is { } expired)
    {
        app.Logger.LogInformation(
            "event=expired-left room={Room} clientId={ClientId} memberId={MemberId} connectionId={ConnectionId} reason=expired-on-connect",
            room,
            expired.ClientId,
            expired.Id,
            expired.ConnectionId);
        await registry.BroadcastLeftAsync(expired);
        await RoomRegistry.CloseSocketAsync(expired.Socket, "reconnect expired");
    }

    if (result.Resumed)
    {
        app.Logger.LogInformation(
            "event=resume room={Room} clientId={ClientId} memberId={MemberId} connectionId={ConnectionId}",
            room,
            member.ClientId,
            member.Id,
            connectionId);
        if (result.PreviousSocket is { } previousSocket)
        {
            await RoomRegistry.CloseSocketAsync(previousSocket, "replaced by reconnect");
        }
    }
    else
    {
        app.Logger.LogInformation(
            "event=join room={Room} clientId={ClientId} memberId={MemberId} connectionId={ConnectionId} name={Name} device={Device}",
            room,
            member.ClientId,
            member.Id,
            connectionId,
            name,
            device);
    }

    try
    {
        await registry.SendWelcomeAsync(member);
        await registry.SendSnapshotAsync(member);
        await registry.SendRoomAvatarsAsync(member);
        await registry.BroadcastMemberAsync(member, includeSelf: false);
        if (!result.Resumed)
        {
            await registry.BroadcastJoinedAsync(member);
        }

        await registry.PumpAsync(member, socket, connectionId, context.RequestAborted);
    }
    catch (Exception ex) when (ex is WebSocketException or OperationCanceledException)
    {
        // client went away; fall through to cleanup
    }
    finally
    {
        await registry.DisconnectAsync(member, connectionId);
    }
});

// 后台维护循环：清理超时成员 + 每 6 小时自动回收 7 天无活跃的好友自建房
_ = Task.Run(async () =>
{
    var sweepMs = (int)ReadEnvLong("NINEMROOM_SWEEP_MS", 5_000L, min: 100L);
    var nextRoomPruneAt = DateTimeOffset.UtcNow.AddMinutes(1);

    while (!app.Lifetime.ApplicationStopping.IsCancellationRequested)
    {
        try
        {
            await Task.Delay(TimeSpan.FromMilliseconds(sweepMs), app.Lifetime.ApplicationStopping);
        }
        catch (OperationCanceledException)
        {
            break;
        }

        await registry.SweepAsync();

        var now = DateTimeOffset.UtcNow;
        if (now >= nextRoomPruneAt)
        {
            nextRoomPruneAt = now.AddHours(6);
            try
            {
                var pruned = database.PruneInactiveUserRooms(friendRoomInactiveDays);
                foreach (var code in pruned)
                {
                    await registry.DropRoomAsync(code);
                    app.Logger.LogInformation("event=prune-inactive-room room={Room}", code);
                }
            }
            catch (Exception ex)
            {
                app.Logger.LogWarning(ex, "prune inactive rooms failed");
            }
        }
    }
});

app.Run();

static long ReadEnvLong(string name, long fallback, long min)
{
    if (long.TryParse(Environment.GetEnvironmentVariable(name), out var parsed) && parsed >= min)
    {
        return parsed;
    }

    return fallback;
}

static string Clean(Microsoft.Extensions.Primitives.StringValues value, string fallback)
{
    var text = value.ToString().Trim();
    if (string.IsNullOrEmpty(text))
    {
        return fallback;
    }

    return text.Length <= 32 ? text : text[..32];
}
