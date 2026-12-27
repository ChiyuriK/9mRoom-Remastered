using System.Security.Cryptography;
using System.Text.Json;

namespace NineMRoom.Server;

public static class RoomEndpoints
{
    private const string FriendCodeAlphabet = "abcdefghjkmnpqrstuvwxyz23456789";

    public static readonly string[] ServerCapabilities =
    [
        "sync_v2",
        "sync_push",
        "heatmap_90d",
        "friend_rooms",
        "lock_grace"
    ];

    public static void MapRoomEndpoints(
        this WebApplication app,
        ServerDatabase database,
        RoomRegistry registry,
        FriendRoomLimiter friendRoomLimiter,
        string serverVersion,
        int friendRoomInactiveDays)
    {
        app.MapGet("/healthz", () => Results.Ok(new
        {
            ok = true,
            version = serverVersion,
            serverTime = DateTimeOffset.UtcNow.ToUnixTimeMilliseconds(),
            rooms = database.ListRooms().Count,
            members = registry.MemberCount,
            onlineMembers = registry.OnlineMemberCount,
            capabilities = ServerCapabilities
        }));

        var debugEnabled = app.Environment.IsDevelopment() ||
            string.Equals(
                Environment.GetEnvironmentVariable("NINEMROOM_DEBUG"),
                "1",
                StringComparison.OrdinalIgnoreCase);
        if (debugEnabled)
        {
            app.MapGet("/debug/room/{id}", (string id) =>
            {
                var room = registry.DebugRoom(id);
                return room is null ? Results.NotFound() : Results.Ok(room);
            });
        }

        app.MapGet("/api/rooms/{code}", (string code) =>
        {
            var normalized = code.Trim().ToLowerInvariant();
            if (normalized.Length is 0 or > 64)
            {
                return Results.BadRequest(new { error = "invalid room code" });
            }

            var room = database.GetRoom(normalized);
            return Results.Ok(new
            {
                code = normalized,
                exists = room is not null,
                kind = room?.Kind ?? string.Empty,
                name = room?.Name ?? string.Empty,
                online = registry.OnlineCount(normalized)
            });
        });

        app.MapPost("/api/rooms/create", async (HttpContext context) =>
        {
            var allowFriendRooms = !string.Equals(
                Environment.GetEnvironmentVariable("NINEMROOM_DISABLE_FRIEND_ROOMS"),
                "1",
                StringComparison.OrdinalIgnoreCase);
            if (!allowFriendRooms)
            {
                return Results.Json(new { error = "friend_rooms_disabled" }, statusCode: StatusCodes.Status403Forbidden);
            }

            var ip = context.Request.Headers["X-Forwarded-For"].ToString().Split(',').FirstOrDefault()?.Trim();
            if (string.IsNullOrWhiteSpace(ip))
            {
                ip = context.Connection.RemoteIpAddress?.ToString() ?? "unknown";
            }

            var currentUserRooms = database.CountUserRooms();
            if (!friendRoomLimiter.TryAcquire(ip, currentUserRooms, out var reason))
            {
                var statusCode = reason == "rate_limited"
                    ? StatusCodes.Status429TooManyRequests
                    : StatusCodes.Status503ServiceUnavailable;
                return Results.Json(new { error = reason }, statusCode: statusCode);
            }

            var roomName = "好友自习室";
            if (context.Request.ContentLength is > 0)
            {
                try
                {
                    using var doc = await JsonDocument.ParseAsync(context.Request.Body, cancellationToken: context.RequestAborted);
                    if (doc.RootElement.ValueKind == JsonValueKind.Object &&
                        doc.RootElement.TryGetProperty("name", out var nameEl) &&
                        nameEl.ValueKind == JsonValueKind.String)
                    {
                        var candidate = (nameEl.GetString() ?? string.Empty).Trim();
                        if (candidate.Length is >= 1 and <= 40)
                        {
                            roomName = candidate;
                        }
                    }
                }
                catch (JsonException)
                {
                    return Results.BadRequest(new { error = "bad_json" });
                }
            }

            var ownerToken = "own_" + Convert.ToHexString(RandomNumberGenerator.GetBytes(20)).ToLowerInvariant();
            var ownerTokenHash = ServerDatabase.HashOwnerToken(ownerToken);

            string? createdCode = null;
            for (var attempt = 0; attempt < 8; attempt++)
            {
                var candidateCode = GenerateFriendCode(6);
                if (database.CreateRoom(candidateCode, roomName, "user", ownerAdminId: null, ownerTokenHash: ownerTokenHash))
                {
                    createdCode = candidateCode;
                    break;
                }
            }

            if (createdCode is null)
            {
                return Results.Json(new { error = "code_generation_failed" }, statusCode: StatusCodes.Status500InternalServerError);
            }

            return Results.Ok(new
            {
                code = createdCode,
                name = roomName,
                kind = "user",
                ownerToken,
                inactiveExpireDays = friendRoomInactiveDays,
                createdAt = DateTimeOffset.UtcNow.ToString("O")
            });
        });

        app.MapPost("/api/rooms/{code}/rename", async (string code, HttpContext context) =>
        {
            var normalized = code.Trim().ToLowerInvariant();
            if (normalized.Length is 0 or > 64)
            {
                return Results.BadRequest(new { error = "invalid_room_code", message = "房间码不合法" });
            }

            string newName;
            string ownerToken;
            try
            {
                using var doc = await JsonDocument.ParseAsync(context.Request.Body, cancellationToken: context.RequestAborted);
                var root = doc.RootElement;
                newName = root.TryGetProperty("name", out var nEl) && nEl.ValueKind == JsonValueKind.String
                    ? (nEl.GetString() ?? string.Empty).Trim()
                    : string.Empty;
                ownerToken = root.TryGetProperty("ownerToken", out var tEl) && tEl.ValueKind == JsonValueKind.String
                    ? (tEl.GetString() ?? string.Empty).Trim()
                    : context.Request.Headers["X-Room-Owner-Token"].ToString().Trim();
            }
            catch (JsonException)
            {
                return Results.BadRequest(new { error = "bad_json", message = "请求格式错误" });
            }

            if (newName.Length is 0 or > 40)
            {
                return Results.BadRequest(new { error = "invalid_name", message = "房间名需要 1–40 个字符" });
            }

            if (!database.VerifyRoomOwner(normalized, ownerToken))
            {
                return Results.Json(new { error = "forbidden", message = "仅房主可修改房间名" }, statusCode: StatusCodes.Status403Forbidden);
            }

            if (!database.RenameRoom(normalized, newName))
            {
                return Results.NotFound(new { error = "not_found", message = "房间不存在" });
            }

            await registry.BroadcastRoomRenamedAsync(normalized, newName);
            return Results.Ok(new { ok = true, code = normalized, name = newName });
        });

        app.MapGet("/pair", (HttpContext context) =>
        {
            var origin = ResolvePublicOrigin(context);
            var k = context.Request.Query["k"].ToString().Trim();
            var r = context.Request.Query["r"].ToString().Trim();
            var exp = context.Request.Query["exp"].ToString().Trim();
            var deepLink = $"9mroom://pair?s={Uri.EscapeDataString(origin)}&k={Uri.EscapeDataString(k)}&r={Uri.EscapeDataString(r)}&exp={Uri.EscapeDataString(exp)}";
            return Results.Content(
                BuildAppJumpHtml(
                    title: "9mRoom+ 跨端配对",
                    heading: "跨端一键配对",
                    subtitle: "正在尝试唤起 9mRoom+ 导入服务器、同步码与当前房间…",
                    buttonText: "打开 9mRoom+ 完成配对",
                    deepLink: deepLink,
                    copyText: deepLink,
                    copyButtonText: "复制配对码（若未自动跳转）"),
                "text/html; charset=utf-8");
        });

        app.MapGet("/join", (HttpContext context) =>
        {
            var origin = ResolvePublicOrigin(context);
            var r = context.Request.Query["r"].ToString().Trim().ToLowerInvariant();
            var room = string.IsNullOrWhiteSpace(r) ? null : database.GetRoom(r);
            var roomTitle = room is null ? r : $"{room.Name}（{room.Code}）";
            var deepLink = $"9mroom://join?s={Uri.EscapeDataString(origin)}&r={Uri.EscapeDataString(r)}";
            var copyInvite = $"来 9mRoom+ 一起自习！\n服务器：{origin}\n房间码：{r}";
            return Results.Content(
                BuildAppJumpHtml(
                    title: "加入 9mRoom+ 自习室",
                    heading: string.IsNullOrWhiteSpace(roomTitle) ? "加入 9mRoom+ 自习室" : $"加入 {roomTitle}",
                    subtitle: $"服务器：{origin}",
                    buttonText: "打开 9mRoom+ 加入房间",
                    deepLink: deepLink,
                    copyText: copyInvite,
                    copyButtonText: "复制邀请信息"),
                "text/html; charset=utf-8");
        });
    }

    private static string ResolvePublicOrigin(HttpContext context)
    {
        var proto = context.Request.Headers["X-Forwarded-Proto"].ToString().Split(',').FirstOrDefault()?.Trim();
        if (string.IsNullOrWhiteSpace(proto))
        {
            proto = context.Request.Scheme;
        }

        var host = context.Request.Headers["X-Forwarded-Host"].ToString().Split(',').FirstOrDefault()?.Trim();
        if (string.IsNullOrWhiteSpace(host))
        {
            host = context.Request.Host.Value;
        }

        return $"{proto}://{host}".TrimEnd('/');
    }

    private static string BuildAppJumpHtml(
        string title,
        string heading,
        string subtitle,
        string buttonText,
        string deepLink,
        string copyText,
        string copyButtonText)
    {
        var eTitle = System.Net.WebUtility.HtmlEncode(title);
        var eHeading = System.Net.WebUtility.HtmlEncode(heading);
        var eSubtitle = System.Net.WebUtility.HtmlEncode(subtitle);
        var eBtn = System.Net.WebUtility.HtmlEncode(buttonText);
        var eCopyBtn = System.Net.WebUtility.HtmlEncode(copyButtonText);
        var eLink = System.Net.WebUtility.HtmlEncode(deepLink);
        var jsLink = JsonSerializer.Serialize(deepLink);
        var jsCopy = JsonSerializer.Serialize(copyText);

        return $$"""
        <!doctype html>
        <html lang="zh-CN">
        <head>
        <meta charset="utf-8">
        <meta name="viewport" content="width=device-width,initial-scale=1">
        <title>{{eTitle}}</title>
        <style>
          *{box-sizing:border-box}
          body{margin:0;min-height:100vh;display:flex;align-items:center;justify-content:center;padding:24px;background:#121218;color:#f2f2f6;font:15px/1.5 -apple-system,BlinkMacSystemFont,"Segoe UI","PingFang SC","Microsoft YaHei UI",sans-serif}
          .card{width:100%;max-width:380px;background:#1d1d26;border:1px solid #303040;border-radius:20px;padding:28px 22px;text-align:center}
          h1{margin:0 0 8px;font-size:21px}
          p{margin:0 0 20px;color:#a8a8b8;font-size:14px;word-break:break-all}
          .btn{display:block;width:100%;padding:13px 16px;border-radius:12px;border:0;font-size:15px;font-weight:600;text-decoration:none;cursor:pointer;margin-bottom:10px}
          .primary{background:#d96295;color:#fff}
          .secondary{background:#2a2a36;color:#ececf2}
          .hint{margin:8px 0 0;font-size:12.5px;color:#8e8ea0}
        </style>
        </head>
        <body>
          <div class="card">
            <h1>{{eHeading}}</h1>
            <p>{{eSubtitle}}</p>
            <a class="btn primary" href="{{eLink}}">{{eBtn}}</a>
            <button class="btn secondary" id="copyBtn" type="button">{{eCopyBtn}}</button>
            <div class="hint" id="tip">如果在微信 / QQ 内打开，可点右上角「在浏览器中打开」或直接复制后回到 9mRoom+ 粘贴导入。</div>
          </div>
          <script>
            var deepLink = {{jsLink}};
            var copyVal = {{jsCopy}};
            setTimeout(function(){ window.location.href = deepLink; }, 120);
            document.getElementById('copyBtn').addEventListener('click', function(){
              if (navigator.clipboard && navigator.clipboard.writeText) {
                navigator.clipboard.writeText(copyVal).then(function(){
                  document.getElementById('tip').textContent = '已复制，请切回 9mRoom+ 粘贴导入';
                });
              } else {
                var ta = document.createElement('textarea');
                ta.value = copyVal;
                document.body.appendChild(ta);
                ta.select();
                document.execCommand('copy');
                document.body.removeChild(ta);
                document.getElementById('tip').textContent = '已复制，请切回 9mRoom+ 粘贴导入';
              }
            });
          </script>
        </body>
        </html>
        """;
    }

    private static string GenerateFriendCode(int length)
    {
        var chars = new char[length];
        for (var i = 0; i < length; i++)
        {
            chars[i] = FriendCodeAlphabet[RandomNumberGenerator.GetInt32(FriendCodeAlphabet.Length)];
        }

        return new string(chars);
    }
}
