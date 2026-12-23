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

            string? createdCode = null;
            for (var attempt = 0; attempt < 8; attempt++)
            {
                var candidateCode = GenerateFriendCode(6);
                if (database.CreateRoom(candidateCode, roomName, "user", ownerAdminId: null))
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
                inactiveExpireDays = friendRoomInactiveDays,
                createdAt = DateTimeOffset.UtcNow.ToString("O")
            });
        });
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
