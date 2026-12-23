using System.Text;
using System.Text.Json;

namespace NineMRoom.Server;

public static class SyncEndpoints
{
    public const string SyncKeyHeader = "X-Sync-Key";

    public static void MapSyncEndpoints(this WebApplication app, SyncStore store, RoomRegistry? registry = null)
    {
        SyncSpaceInfo? Authenticate(HttpContext context)
        {
            var key = context.Request.Headers[SyncKeyHeader].ToString();
            return store.ResolveSpace(key);
        }

        app.MapPost("/api/sync/spaces", async (HttpContext context) =>
        {
            string? deviceId = null;
            string? deviceType = null;
            string? deviceName = null;

            if (context.Request.ContentLength is > 0)
            {
                try
                {
                    using var doc = await JsonDocument.ParseAsync(context.Request.Body, cancellationToken: context.RequestAborted);
                    if (doc.RootElement.ValueKind == JsonValueKind.Object)
                    {
                        deviceId = ReadString(doc.RootElement, "deviceId");
                        deviceType = ReadString(doc.RootElement, "deviceType");
                        deviceName = ReadString(doc.RootElement, "deviceName");
                    }
                }
                catch (JsonException)
                {
                    return Results.BadRequest(new { error = "bad_json" });
                }
            }

            var (syncKey, createdAt) = store.CreateSpace(deviceId, deviceType, deviceName);
            return Results.Ok(new { syncKey, createdAt });
        });

        app.MapGet("/api/sync/spaces/me", (HttpContext context) =>
        {
            var space = Authenticate(context);
            if (space is null)
            {
                return Results.Json(new { error = "invalid_sync_key" }, statusCode: StatusCodes.Status401Unauthorized);
            }

            var overview = store.GetSpaceOverview(space.SpaceId);
            return overview is null
                ? Results.Json(new { error = "invalid_sync_key" }, statusCode: StatusCodes.Status401Unauthorized)
                : Results.Ok(overview);
        });

        app.MapGet("/api/sync/blobs/{ns}", (HttpContext context, string ns) =>
        {
            var space = Authenticate(context);
            if (space is null)
            {
                return Results.Json(new { error = "invalid_sync_key" }, statusCode: StatusCodes.Status401Unauthorized);
            }

            if (!SyncStore.IsValidNamespace(ns))
            {
                return Results.BadRequest(new { error = "invalid_namespace" });
            }

            var blob = store.GetBlob(space.SpaceId, ns);
            return blob is null
                ? Results.NotFound(new { error = "not_found" })
                : Results.Ok(blob);
        });

        app.MapPut("/api/sync/blobs/{ns}", async (HttpContext context, string ns) =>
        {
            var space = Authenticate(context);
            if (space is null)
            {
                return Results.Json(new { error = "invalid_sync_key" }, statusCode: StatusCodes.Status401Unauthorized);
            }

            if (!SyncStore.IsValidNamespace(ns))
            {
                return Results.BadRequest(new { error = "invalid_namespace" });
            }

            JsonDocument doc;
            try
            {
                doc = await JsonDocument.ParseAsync(context.Request.Body, cancellationToken: context.RequestAborted);
            }
            catch (JsonException)
            {
                return Results.BadRequest(new { error = "bad_json" });
            }

            using (doc)
            {
                var root = doc.RootElement;
                if (root.ValueKind != JsonValueKind.Object || !root.TryGetProperty("payload", out var payloadElement))
                {
                    return Results.BadRequest(new { error = "payload_required" });
                }

                var rawPayload = payloadElement.GetRawText();
                if (Encoding.UTF8.GetByteCount(rawPayload) > SyncStore.MaxBlobBytes)
                {
                    return Results.BadRequest(new { error = "payload_too_large" });
                }

                var baseRevision = ReadLong(root, "baseRevision");
                var force = root.TryGetProperty("force", out var forceEl) && forceEl.ValueKind == JsonValueKind.True;
                var deviceId = ReadString(root, "deviceId") ?? "unknown";

                var result = store.PutBlob(space.SpaceId, ns, baseRevision, force, deviceId, rawPayload);
                if (result.Conflict)
                {
                    return Results.Conflict(new
                    {
                        error = "revision_conflict",
                        current = result.Record
                    });
                }

                if (registry is not null)
                {
                    _ = registry.BroadcastSyncUpdatedAsync(
                        space.SpaceId,
                        result.Record.Namespace,
                        result.Record.Revision,
                        deviceId);
                }

                return Results.Ok(new
                {
                    @namespace = result.Record.Namespace,
                    revision = result.Record.Revision,
                    updatedAt = result.Record.UpdatedAt
                });
            }
        });

        app.MapPut("/api/sync/usage/daily/{date}", async (HttpContext context, string date) =>
        {
            var space = Authenticate(context);
            if (space is null)
            {
                return Results.Json(new { error = "invalid_sync_key" }, statusCode: StatusCodes.Status401Unauthorized);
            }

            if (!SyncStore.IsValidDate(date))
            {
                return Results.BadRequest(new { error = "invalid_date" });
            }

            JsonDocument doc;
            try
            {
                doc = await JsonDocument.ParseAsync(context.Request.Body, cancellationToken: context.RequestAborted);
            }
            catch (JsonException)
            {
                return Results.BadRequest(new { error = "bad_json" });
            }

            using (doc)
            {
                var root = doc.RootElement;
                if (root.ValueKind != JsonValueKind.Object)
                {
                    return Results.BadRequest(new { error = "bad_payload" });
                }

                var deviceId = (ReadString(root, "deviceId") ?? string.Empty).Trim();
                if (deviceId.Length == 0)
                {
                    return Results.BadRequest(new { error = "device_id_required" });
                }

                var deviceType = ReadString(root, "deviceType") ?? "windows";
                var deviceName = ReadString(root, "deviceName") ?? deviceType;
                var totalSeconds = ReadLong(root, "totalSeconds");
                if (totalSeconds is < 0 or > 86_400)
                {
                    return Results.BadRequest(new { error = "invalid_total_seconds" });
                }

                var categories = new Dictionary<string, long>(StringComparer.OrdinalIgnoreCase);
                if (root.TryGetProperty("categories", out var catsElement) && catsElement.ValueKind == JsonValueKind.Object)
                {
                    foreach (var prop in catsElement.EnumerateObject())
                    {
                        if (categories.Count >= 32)
                        {
                            break;
                        }

                        var key = prop.Name.Trim().ToLowerInvariant();
                        if (key.Length is 0 or > 32)
                        {
                            continue;
                        }

                        if (prop.Value.ValueKind == JsonValueKind.Number && prop.Value.TryGetInt64(out var sec) && sec is >= 0 and <= 86_400)
                        {
                            categories[key] = sec;
                        }
                    }
                }

                var topApps = new List<UsageTopAppDto>();
                if (root.TryGetProperty("topApps", out var appsElement) && appsElement.ValueKind == JsonValueKind.Array)
                {
                    foreach (var item in appsElement.EnumerateArray())
                    {
                        if (topApps.Count >= 30)
                        {
                            break;
                        }

                        if (item.ValueKind != JsonValueKind.Object)
                        {
                            continue;
                        }

                        var appId = (ReadString(item, "appId") ?? string.Empty).Trim();
                        var name = (ReadString(item, "name") ?? appId).Trim();
                        var category = (ReadString(item, "category") ?? "other").Trim().ToLowerInvariant();
                        var seconds = ReadLong(item, "seconds");
                        if (appId.Length == 0 || seconds is < 0 or > 86_400)
                        {
                            continue;
                        }

                        topApps.Add(new UsageTopAppDto(
                            appId.Length <= 64 ? appId : appId[..64],
                            name.Length <= 80 ? name : name[..80],
                            category.Length <= 32 ? category : category[..32],
                            seconds));
                    }
                }

                var updatedAt = store.PutUsageDaily(
                    space.SpaceId,
                    date,
                    deviceId,
                    deviceType,
                    deviceName,
                    totalSeconds,
                    categories,
                    topApps);

                return Results.Ok(new { ok = true, date, updatedAt });
            }
        });

        app.MapGet("/api/sync/usage/daily", (HttpContext context) =>
        {
            var space = Authenticate(context);
            if (space is null)
            {
                return Results.Json(new { error = "invalid_sync_key" }, statusCode: StatusCodes.Status401Unauthorized);
            }

            var days = 7;
            if (int.TryParse(context.Request.Query["days"], out var parsedDays))
            {
                days = Math.Clamp(parsedDays, 1, 90);
            }

            var entries = store.GetUsageDaily(space.SpaceId, days);
            return Results.Ok(new { days, entries });
        });

        app.MapGet("/api/sync/heatmap", (HttpContext context) =>
        {
            var space = Authenticate(context);
            if (space is null)
            {
                return Results.Json(new { error = "invalid_sync_key" }, statusCode: StatusCodes.Status401Unauthorized);
            }

            var days = 90;
            if (int.TryParse(context.Request.Query["days"], out var parsedDays))
            {
                days = Math.Clamp(parsedDays, 7, 180);
            }

            var entries = store.GetHeatmap(space.SpaceId, days);
            return Results.Ok(new { days, entries });
        });
    }

    private static string? ReadString(JsonElement element, string name) =>
        element.TryGetProperty(name, out var prop) && prop.ValueKind == JsonValueKind.String
            ? prop.GetString()
            : null;

    private static long ReadLong(JsonElement element, string name) =>
        element.TryGetProperty(name, out var prop) && prop.ValueKind == JsonValueKind.Number && prop.TryGetInt64(out var val)
            ? val
            : 0;
}
