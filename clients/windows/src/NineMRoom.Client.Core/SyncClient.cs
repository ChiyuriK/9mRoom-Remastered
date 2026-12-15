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

    public static async Task<IReadOnlyList<RemoteUsageDailyEntry>> GetUsageDailyAsync(
        string serverBase,
        string syncKey,
        int days = 7,
        CancellationToken cancellationToken = default)
    {
        var clamped = Math.Clamp(days, 1, 30);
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
