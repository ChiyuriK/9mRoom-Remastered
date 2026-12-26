using System.Net.Http;
using System.Text;
using System.Text.Json;

namespace NineMRoom.Client.Core;

public sealed record SyncDeviceOverview(
    string DeviceId,
    string DeviceType,
    string DeviceName,
    string LastSeenAt);

public sealed record SyncSpaceStatus(
    bool Valid,
    string CreatedAt,
    string UpdatedAt,
    IReadOnlyList<SyncDeviceOverview> Devices,
    IReadOnlyList<string> Namespaces);

public sealed record RemoteUsageDailyEntry(
    string Date,
    string DeviceId,
    string DeviceType,
    string DeviceName,
    long TotalSeconds,
    Dictionary<string, long> Categories,
    IReadOnlyList<UsageAppSummary> TopApps,
    string UpdatedAt);

public sealed record SyncBlobEnvelope<T>(
    string Namespace,
    long Revision,
    string UpdatedAt,
    string UpdatedBy,
    T? Payload);

public sealed record SyncBlobPutResponse<T>(
    bool Conflict,
    long Revision,
    string UpdatedAt,
    T? ServerPayload);

public sealed record HeatmapDayEntry(
    string Date,
    long TotalSeconds,
    long StudySeconds,
    int Level);

public sealed record FriendRoomCreated(
    string Code,
    string Name);

public sealed class SyncClient
{
    private const string SyncKeyHeader = "X-Sync-Key";
    private static readonly JsonSerializerOptions Json = new(JsonSerializerDefaults.Web);
    private static readonly HttpClient Http = new() { Timeout = TimeSpan.FromSeconds(10) };

    public static async Task<(string SyncKey, string CreatedAt)> CreateSpaceAsync(
        string serverBase,
        string deviceId,
        string deviceType,
        string deviceName,
        CancellationToken cancellationToken = default)
    {
        var url = NormalizeBase(serverBase) + "/api/sync/spaces";
        var body = JsonSerializer.Serialize(new
        {
            deviceId,
            deviceType,
            deviceName
        }, Json);

        using var request = new HttpRequestMessage(HttpMethod.Post, url)
        {
            Content = new StringContent(body, Encoding.UTF8, "application/json")
        };
        using var response = await Http.SendAsync(request, cancellationToken);
        response.EnsureSuccessStatusCode();
        var text = await response.Content.ReadAsStringAsync(cancellationToken);
        using var doc = JsonDocument.Parse(text);
        var root = doc.RootElement;
        return (
            root.GetProperty("syncKey").GetString() ?? string.Empty,
            root.TryGetProperty("createdAt", out var c) ? c.GetString() ?? string.Empty : string.Empty);
    }

    public static async Task<SyncSpaceStatus?> GetSpaceOverviewAsync(
        string serverBase,
        string syncKey,
        CancellationToken cancellationToken = default)
    {
        var url = NormalizeBase(serverBase) + "/api/sync/spaces/me";
        using var request = new HttpRequestMessage(HttpMethod.Get, url);
        request.Headers.Add(SyncKeyHeader, syncKey.Trim());
        using var response = await Http.SendAsync(request, cancellationToken);
        if (response.StatusCode == System.Net.HttpStatusCode.Unauthorized)
        {
            return null;
        }

        response.EnsureSuccessStatusCode();
        var text = await response.Content.ReadAsStringAsync(cancellationToken);
        return JsonSerializer.Deserialize<SyncSpaceStatus>(text, Json);
    }

    public static async Task PutUsageDailyAsync(
        string serverBase,
        string syncKey,
        string date,
        string deviceId,
        string deviceType,
        string deviceName,
        UsageDaySummary summary,
        CancellationToken cancellationToken = default)
    {
        var url = $"{NormalizeBase(serverBase)}/api/sync/usage/daily/{Uri.EscapeDataString(date)}";
        var categories = summary.Categories.ToDictionary(c => c.Category, c => c.Seconds);
        var body = JsonSerializer.Serialize(new
        {
            deviceId,
            deviceType,
            deviceName,
            totalSeconds = summary.TotalSeconds,
            categories,
            topApps = summary.TopApps.Take(30).Select(a => new
            {
                appId = a.AppId,
                name = a.Name,
                category = a.Category,
                seconds = a.Seconds
            })
        }, Json);

        using var request = new HttpRequestMessage(HttpMethod.Put, url)
        {
            Content = new StringContent(body, Encoding.UTF8, "application/json")
        };
        request.Headers.Add(SyncKeyHeader, syncKey.Trim());
        using var response = await Http.SendAsync(request, cancellationToken);
        response.EnsureSuccessStatusCode();
    }

    public static async Task<HashSet<string>> ProbeCapabilitiesAsync(
        string serverBase,
        CancellationToken cancellationToken = default)
    {
        var set = new HashSet<string>(StringComparer.OrdinalIgnoreCase);
        try
        {
            var url = NormalizeBase(serverBase) + "/healthz";
            using var response = await Http.GetAsync(url, cancellationToken);
            if (!response.IsSuccessStatusCode)
            {
                return set;
            }

            var text = await response.Content.ReadAsStringAsync(cancellationToken);
            using var doc = JsonDocument.Parse(text);
            if (doc.RootElement.TryGetProperty("capabilities", out var caps) &&
                caps.ValueKind == JsonValueKind.Array)
            {
                foreach (var item in caps.EnumerateArray())
                {
                    var s = item.GetString();
                    if (!string.IsNullOrWhiteSpace(s))
                    {
                        set.Add(s);
                    }
                }
            }
        }
        catch
        {
            // 旧服务端或网络失败时返回空集合，安全降级
        }

        return set;
    }

    public static async Task<FriendRoomCreated> CreateFriendRoomAsync(
        string serverBase,
        string name,
        CancellationToken cancellationToken = default)
    {
        var url = NormalizeBase(serverBase) + "/api/rooms/create";
        var body = JsonSerializer.Serialize(new { name = (name ?? string.Empty).Trim() }, Json);
        using var request = new HttpRequestMessage(HttpMethod.Post, url)
        {
            Content = new StringContent(body, Encoding.UTF8, "application/json")
        };
        using var response = await Http.SendAsync(request, cancellationToken);
        var text = await response.Content.ReadAsStringAsync(cancellationToken);
        if (!response.IsSuccessStatusCode)
        {
            var errMsg = $"创建失败 ({(int)response.StatusCode})";
            try
            {
                using var errDoc = JsonDocument.Parse(text);
                if (errDoc.RootElement.TryGetProperty("message", out var m) && m.ValueKind == JsonValueKind.String)
                {
                    errMsg = m.GetString() ?? errMsg;
                }
            }
            catch
            {
                // ignore
            }

            throw new InvalidOperationException(errMsg);
        }

        using var doc = JsonDocument.Parse(text);
        var root = doc.RootElement;
        return new FriendRoomCreated(Str(root, "code"), Str(root, "name"));
    }

    public static async Task<IReadOnlyList<HeatmapDayEntry>> GetHeatmapAsync(
        string serverBase,
        string syncKey,
        int days = 90,
        CancellationToken cancellationToken = default)
    {
        var clamped = Math.Clamp(days, 7, 90);
        var url = $"{NormalizeBase(serverBase)}/api/sync/heatmap?days={clamped}";
        using var request = new HttpRequestMessage(HttpMethod.Get, url);
        request.Headers.Add(SyncKeyHeader, syncKey.Trim());
        using var response = await Http.SendAsync(request, cancellationToken);
        if (response.StatusCode == System.Net.HttpStatusCode.NotFound)
        {
            return Array.Empty<HeatmapDayEntry>();
        }

        response.EnsureSuccessStatusCode();
        var text = await response.Content.ReadAsStringAsync(cancellationToken);
        using var doc = JsonDocument.Parse(text);
        if (!doc.RootElement.TryGetProperty("entries", out var daysEl) || daysEl.ValueKind != JsonValueKind.Array)
        {
            if (!doc.RootElement.TryGetProperty("days", out daysEl) || daysEl.ValueKind != JsonValueKind.Array)
            {
                return Array.Empty<HeatmapDayEntry>();
            }
        }

        var result = new List<HeatmapDayEntry>();
        foreach (var item in daysEl.EnumerateArray())
        {
            var lvl = item.TryGetProperty("level", out var lvlEl) && lvlEl.ValueKind == JsonValueKind.Number && lvlEl.TryGetInt32(out var l)
                ? l
                : 0;
            var totalSec = Long(item, "totalSeconds");
            if (totalSec <= 0)
            {
                totalSec = Long(item, "totalScreenSeconds");
            }

            var focusSec = Math.Max(Long(item, "focusSeconds"), Long(item, "studySeconds"));
            result.Add(new HeatmapDayEntry(
                Str(item, "date"),
                totalSec,
                focusSec,
                lvl));
        }

        return result;
    }

    public static async Task<IReadOnlyList<RemoteUsageDailyEntry>> GetUsageDailyAsync(
        string serverBase,
        string syncKey,
        int days = 7,
        CancellationToken cancellationToken = default)
    {
        var clamped = Math.Clamp(days, 1, 90);
        var url = $"{NormalizeBase(serverBase)}/api/sync/usage/daily?days={clamped}";
        using var request = new HttpRequestMessage(HttpMethod.Get, url);
        request.Headers.Add(SyncKeyHeader, syncKey.Trim());
        using var response = await Http.SendAsync(request, cancellationToken);
        response.EnsureSuccessStatusCode();
        var text = await response.Content.ReadAsStringAsync(cancellationToken);
        using var doc = JsonDocument.Parse(text);
        if (!doc.RootElement.TryGetProperty("entries", out var entriesEl) || entriesEl.ValueKind != JsonValueKind.Array)
        {
            return Array.Empty<RemoteUsageDailyEntry>();
        }

        var result = new List<RemoteUsageDailyEntry>();
        foreach (var item in entriesEl.EnumerateArray())
        {
            var cats = new Dictionary<string, long>(StringComparer.OrdinalIgnoreCase);
            if (item.TryGetProperty("categories", out var catEl) && catEl.ValueKind == JsonValueKind.Object)
            {
                foreach (var prop in catEl.EnumerateObject())
                {
                    if (prop.Value.ValueKind == JsonValueKind.Number && prop.Value.TryGetInt64(out var v))
                    {
                        cats[prop.Name] = v;
                    }
                }
            }

            var apps = new List<UsageAppSummary>();
            if (item.TryGetProperty("topApps", out var appsEl) && appsEl.ValueKind == JsonValueKind.Array)
            {
                foreach (var app in appsEl.EnumerateArray())
                {
                    apps.Add(new UsageAppSummary(
                        Str(app, "appId"),
                        Str(app, "name"),
                        Str(app, "category"),
                        Long(app, "seconds")));
                }
            }

            result.Add(new RemoteUsageDailyEntry(
                Str(item, "date"),
                Str(item, "deviceId"),
                Str(item, "deviceType"),
                Str(item, "deviceName"),
                Long(item, "totalSeconds"),
                cats,
                apps,
                Str(item, "updatedAt")));
        }

        return result;
    }

    public static async Task<SyncBlobEnvelope<T>?> GetBlobAsync<T>(
        string serverBase,
        string syncKey,
        string ns,
        CancellationToken cancellationToken = default)
    {
        var url = $"{NormalizeBase(serverBase)}/api/sync/blobs/{Uri.EscapeDataString(ns)}";
        using var request = new HttpRequestMessage(HttpMethod.Get, url);
        request.Headers.Add(SyncKeyHeader, syncKey.Trim());
        using var response = await Http.SendAsync(request, cancellationToken);
        if (response.StatusCode == System.Net.HttpStatusCode.NotFound)
        {
            return null;
        }

        response.EnsureSuccessStatusCode();
        var text = await response.Content.ReadAsStringAsync(cancellationToken);
        using var doc = JsonDocument.Parse(text);
        var root = doc.RootElement;
        var payload = root.TryGetProperty("payload", out var payloadEl)
            ? payloadEl.Deserialize<T>(Json)
            : default;

        return new SyncBlobEnvelope<T>(
            Str(root, "namespace"),
            Long(root, "revision"),
            Str(root, "updatedAt"),
            Str(root, "updatedBy"),
            payload);
    }

    public static async Task<SyncBlobPutResponse<T>> PutBlobAsync<T>(
        string serverBase,
        string syncKey,
        string ns,
        long baseRevision,
        string deviceId,
        T payload,
        bool force = false,
        CancellationToken cancellationToken = default)
    {
        var url = $"{NormalizeBase(serverBase)}/api/sync/blobs/{Uri.EscapeDataString(ns)}";
        var body = JsonSerializer.Serialize(new
        {
            baseRevision,
            force,
            deviceId,
            payload
        }, Json);

        using var request = new HttpRequestMessage(HttpMethod.Put, url)
        {
            Content = new StringContent(body, Encoding.UTF8, "application/json")
        };
        request.Headers.Add(SyncKeyHeader, syncKey.Trim());
        using var response = await Http.SendAsync(request, cancellationToken);
        var text = await response.Content.ReadAsStringAsync(cancellationToken);

        if (response.StatusCode == System.Net.HttpStatusCode.Conflict)
        {
            using var conflictDoc = JsonDocument.Parse(text);
            var currentEl = conflictDoc.RootElement.TryGetProperty("current", out var c)
                ? c
                : conflictDoc.RootElement;
            var serverPayload = currentEl.TryGetProperty("payload", out var pEl)
                ? pEl.Deserialize<T>(Json)
                : default;
            return new SyncBlobPutResponse<T>(
                true,
                Long(currentEl, "revision"),
                Str(currentEl, "updatedAt"),
                serverPayload);
        }

        response.EnsureSuccessStatusCode();
        using var okDoc = JsonDocument.Parse(text);
        return new SyncBlobPutResponse<T>(
            false,
            Long(okDoc.RootElement, "revision"),
            Str(okDoc.RootElement, "updatedAt"),
            default);
    }

    private static string NormalizeBase(string serverBase)
    {
        var trimmed = (serverBase ?? string.Empty).Trim().TrimEnd('/');
        if (!trimmed.StartsWith("http://", StringComparison.OrdinalIgnoreCase) &&
            !trimmed.StartsWith("https://", StringComparison.OrdinalIgnoreCase))
        {
            trimmed = "http://" + trimmed;
        }

        return trimmed;
    }

    private static string Str(JsonElement el, string name) =>
        el.TryGetProperty(name, out var prop) && prop.ValueKind == JsonValueKind.String
            ? prop.GetString() ?? string.Empty
            : string.Empty;

    private static long Long(JsonElement el, string name) =>
        el.TryGetProperty(name, out var prop) && prop.ValueKind == JsonValueKind.Number && prop.TryGetInt64(out var v)
            ? v
            : 0;
}
