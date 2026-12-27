using System.Globalization;
using System.Security.Cryptography;
using System.Text;
using System.Text.Json;
using System.Text.RegularExpressions;
using Microsoft.Data.Sqlite;

namespace NineMRoom.Server;

public sealed record SyncSpaceInfo(
    string SpaceId,
    string CreatedAt,
    string UpdatedAt);

public sealed record SyncDeviceInfo(
    string DeviceId,
    string DeviceType,
    string DeviceName,
    string LastSeenAt);

public sealed record SyncSpaceOverview(
    bool Valid,
    string CreatedAt,
    string UpdatedAt,
    IReadOnlyList<SyncDeviceInfo> Devices,
    IReadOnlyList<string> Namespaces);

public sealed record SyncBlobRecord(
    string Namespace,
    long Revision,
    string UpdatedAt,
    string UpdatedBy,
    JsonElement Payload);

public sealed record SyncBlobPutResult(
    bool Conflict,
    SyncBlobRecord Record);

public sealed record UsageTopAppDto(
    string AppId,
    string Name,
    string Category,
    long Seconds);

public sealed record UsageDailyEntry(
    string Date,
    string DeviceId,
    string DeviceType,
    string DeviceName,
    long TotalSeconds,
    Dictionary<string, long> Categories,
    IReadOnlyList<UsageTopAppDto> TopApps,
    string UpdatedAt);

public sealed record HeatmapDayEntry(
    string Date,
    long FocusSeconds,
    long StudySeconds,
    long TotalScreenSeconds,
    int Level)
{
    public long TotalSeconds => TotalScreenSeconds;
}

public sealed class SyncStore
{
    public const int MaxBlobBytes = 256 * 1024;

    private static readonly Regex DateRegex = new(@"^\d{4}-\d{2}-\d{2}$", RegexOptions.Compiled);
    private static readonly HashSet<string> AllowedNamespaces = new(StringComparer.OrdinalIgnoreCase)
    {
        "ctdp",
        "rsip",
        "discipline_rules",
        "preferences",
        "todos",
        "focus_history",
        "app_rules"
    };
    private static readonly HashSet<string> StudyCategories = new(StringComparer.OrdinalIgnoreCase)
    {
        "study",
        "coding",
        "writing",
        "reading",
        "meeting",
        "dev",
        "work",
        "productivity"
    };

    private static readonly JsonSerializerOptions Json = new(JsonSerializerDefaults.Web);
    private readonly string _connectionString;

    public SyncStore(string databasePath)
    {
        var directory = Path.GetDirectoryName(databasePath);
        if (!string.IsNullOrEmpty(directory))
        {
            Directory.CreateDirectory(directory);
        }

        _connectionString = new SqliteConnectionStringBuilder
        {
            DataSource = databasePath,
            Mode = SqliteOpenMode.ReadWriteCreate,
            Cache = SqliteCacheMode.Shared
        }.ToString();

        Initialize();
    }

    private SqliteConnection Open()
    {
        var connection = new SqliteConnection(_connectionString);
        connection.Open();
        return connection;
    }

    private void Initialize()
    {
        using var connection = Open();
        using var command = connection.CreateCommand();
        command.CommandText = """
            PRAGMA journal_mode=WAL;

            CREATE TABLE IF NOT EXISTS sync_spaces (
                space_id TEXT PRIMARY KEY,
                created_at TEXT NOT NULL,
                updated_at TEXT NOT NULL
            );

            CREATE TABLE IF NOT EXISTS sync_devices (
                space_id TEXT NOT NULL,
                device_id TEXT NOT NULL,
                device_type TEXT NOT NULL,
                device_name TEXT NOT NULL,
                last_seen_at TEXT NOT NULL,
                PRIMARY KEY (space_id, device_id)
            );

            CREATE TABLE IF NOT EXISTS sync_blobs (
                space_id TEXT NOT NULL,
                namespace TEXT NOT NULL,
                revision INTEGER NOT NULL,
                updated_at TEXT NOT NULL,
                updated_by TEXT NOT NULL,
                payload TEXT NOT NULL,
                PRIMARY KEY (space_id, namespace)
            );

            CREATE TABLE IF NOT EXISTS sync_usage_daily (
                space_id TEXT NOT NULL,
                device_id TEXT NOT NULL,
                date TEXT NOT NULL,
                device_type TEXT NOT NULL,
                device_name TEXT NOT NULL,
                total_seconds INTEGER NOT NULL,
                category_json TEXT NOT NULL,
                top_apps_json TEXT NOT NULL,
                updated_at TEXT NOT NULL,
                PRIMARY KEY (space_id, device_id, date)
            );

            CREATE INDEX IF NOT EXISTS idx_sync_usage_space_date
                ON sync_usage_daily(space_id, date);
            """;
        command.ExecuteNonQuery();
    }

    public static bool IsValidNamespace(string ns) =>
        !string.IsNullOrWhiteSpace(ns) && AllowedNamespaces.Contains(ns.Trim());

    public static bool IsValidDate(string date) =>
        !string.IsNullOrWhiteSpace(date) &&
        DateRegex.IsMatch(date) &&
        DateOnly.TryParseExact(date, "yyyy-MM-dd", CultureInfo.InvariantCulture, DateTimeStyles.None, out _);

    public static string? HashSyncKey(string? rawKey)
    {
        var key = (rawKey ?? string.Empty).Trim();
        if (key.Length is < 20 or > 128 || !key.StartsWith("9mr_", StringComparison.Ordinal))
        {
            return null;
        }

        return Convert.ToHexString(SHA256.HashData(Encoding.UTF8.GetBytes(key))).ToLowerInvariant();
    }

    public (string SyncKey, string CreatedAt) CreateSpace(string? deviceId, string? deviceType, string? deviceName)
    {
        var rawKey = "9mr_" + Convert.ToHexString(RandomNumberGenerator.GetBytes(20)).ToLowerInvariant();
        var spaceId = Convert.ToHexString(SHA256.HashData(Encoding.UTF8.GetBytes(rawKey))).ToLowerInvariant();
        var now = Now();

        using var connection = Open();
        using var transaction = connection.BeginTransaction();
        using (var command = connection.CreateCommand())
        {
            command.Transaction = transaction;
            command.CommandText = """
                INSERT INTO sync_spaces(space_id, created_at, updated_at)
                VALUES ($space, $created, $updated)
                """;
            command.Parameters.AddWithValue("$space", spaceId);
            command.Parameters.AddWithValue("$created", now);
            command.Parameters.AddWithValue("$updated", now);
            command.ExecuteNonQuery();
        }

        if (!string.IsNullOrWhiteSpace(deviceId))
        {
            UpsertDeviceInternal(connection, transaction, spaceId, deviceId, deviceType, deviceName, now);
        }

        transaction.Commit();
        return (rawKey, now);
    }

    public SyncSpaceInfo? ResolveSpace(string? rawKey)
    {
        var spaceId = HashSyncKey(rawKey);
        if (spaceId is null)
        {
            return null;
        }

        using var connection = Open();
        using var command = connection.CreateCommand();
        command.CommandText = "SELECT space_id, created_at, updated_at FROM sync_spaces WHERE space_id = $space";
        command.Parameters.AddWithValue("$space", spaceId);
        using var reader = command.ExecuteReader();
        return reader.Read()
            ? new SyncSpaceInfo(reader.GetString(0), reader.GetString(1), reader.GetString(2))
            : null;
    }

    public SyncSpaceOverview? GetSpaceOverview(string spaceId)
    {
        using var connection = Open();
        string createdAt;
        string updatedAt;
        using (var spaceCmd = connection.CreateCommand())
        {
            spaceCmd.CommandText = "SELECT created_at, updated_at FROM sync_spaces WHERE space_id = $space";
            spaceCmd.Parameters.AddWithValue("$space", spaceId);
            using var reader = spaceCmd.ExecuteReader();
            if (!reader.Read())
            {
                return null;
            }

            createdAt = reader.GetString(0);
            updatedAt = reader.GetString(1);
        }

        var devices = new List<SyncDeviceInfo>();
        using (var devCmd = connection.CreateCommand())
        {
            devCmd.CommandText = """
                SELECT device_id, device_type, device_name, last_seen_at
                FROM sync_devices
                WHERE space_id = $space
                ORDER BY last_seen_at DESC
                """;
            devCmd.Parameters.AddWithValue("$space", spaceId);
            using var reader = devCmd.ExecuteReader();
            while (reader.Read())
            {
                devices.Add(new SyncDeviceInfo(
                    reader.GetString(0),
                    reader.GetString(1),
                    reader.GetString(2),
                    reader.GetString(3)));
            }
        }

        var namespaces = new List<string>();
        using (var nsCmd = connection.CreateCommand())
        {
            nsCmd.CommandText = "SELECT namespace FROM sync_blobs WHERE space_id = $space ORDER BY namespace";
            nsCmd.Parameters.AddWithValue("$space", spaceId);
            using var reader = nsCmd.ExecuteReader();
            while (reader.Read())
            {
                namespaces.Add(reader.GetString(0));
            }
        }

        return new SyncSpaceOverview(true, createdAt, updatedAt, devices, namespaces);
    }

    public SyncBlobRecord? GetBlob(string spaceId, string ns)
    {
        var normalizedNs = ns.Trim().ToLowerInvariant();
        using var connection = Open();
        using var command = connection.CreateCommand();
        command.CommandText = """
            SELECT namespace, revision, updated_at, updated_by, payload
            FROM sync_blobs
            WHERE space_id = $space AND namespace = $ns
            """;
        command.Parameters.AddWithValue("$space", spaceId);
        command.Parameters.AddWithValue("$ns", normalizedNs);
        using var reader = command.ExecuteReader();
        if (!reader.Read())
        {
            return null;
        }

        using var doc = JsonDocument.Parse(reader.GetString(4));
        return new SyncBlobRecord(
            reader.GetString(0),
            reader.GetInt64(1),
            reader.GetString(2),
            reader.GetString(3),
            doc.RootElement.Clone());
    }

    public SyncBlobPutResult PutBlob(
        string spaceId,
        string ns,
        long baseRevision,
        bool force,
        string deviceId,
        string payloadJson)
    {
        var normalizedNs = ns.Trim().ToLowerInvariant();
        var actor = CleanText(deviceId, "unknown", 64);
        var now = Now();

        using var connection = Open();
        using var transaction = connection.BeginTransaction();

        long currentRevision = 0;
        string currentUpdatedAt = string.Empty;
        string currentUpdatedBy = string.Empty;
        string? currentPayload = null;

        using (var select = connection.CreateCommand())
        {
            select.Transaction = transaction;
            select.CommandText = """
                SELECT revision, updated_at, updated_by, payload
                FROM sync_blobs
                WHERE space_id = $space AND namespace = $ns
                """;
            select.Parameters.AddWithValue("$space", spaceId);
            select.Parameters.AddWithValue("$ns", normalizedNs);
            using var reader = select.ExecuteReader();
            if (reader.Read())
            {
                currentRevision = reader.GetInt64(0);
                currentUpdatedAt = reader.GetString(1);
                currentUpdatedBy = reader.GetString(2);
                currentPayload = reader.GetString(3);
            }
        }

        if (!force && currentRevision != baseRevision)
        {
            transaction.Rollback();
            using var existingDoc = JsonDocument.Parse(currentPayload ?? "{}");
            return new SyncBlobPutResult(
                Conflict: true,
                new SyncBlobRecord(
                    normalizedNs,
                    currentRevision,
                    currentUpdatedAt,
                    currentUpdatedBy,
                    existingDoc.RootElement.Clone()));
        }

        var nextRevision = currentRevision + 1;
        using (var upsert = connection.CreateCommand())
        {
            upsert.Transaction = transaction;
            upsert.CommandText = """
                INSERT INTO sync_blobs(space_id, namespace, revision, updated_at, updated_by, payload)
                VALUES ($space, $ns, $rev, $updated, $by, $payload)
                ON CONFLICT(space_id, namespace) DO UPDATE SET
                    revision = excluded.revision,
                    updated_at = excluded.updated_at,
                    updated_by = excluded.updated_by,
                    payload = excluded.payload
                """;
            upsert.Parameters.AddWithValue("$space", spaceId);
            upsert.Parameters.AddWithValue("$ns", normalizedNs);
            upsert.Parameters.AddWithValue("$rev", nextRevision);
            upsert.Parameters.AddWithValue("$updated", now);
            upsert.Parameters.AddWithValue("$by", actor);
            upsert.Parameters.AddWithValue("$payload", payloadJson);
            upsert.ExecuteNonQuery();
        }

        TouchSpaceInternal(connection, transaction, spaceId, now);
        transaction.Commit();

        using var savedDoc = JsonDocument.Parse(payloadJson);
        return new SyncBlobPutResult(
            Conflict: false,
            new SyncBlobRecord(normalizedNs, nextRevision, now, actor, savedDoc.RootElement.Clone()));
    }

    public string PutUsageDaily(
        string spaceId,
        string date,
        string deviceId,
        string deviceType,
        string deviceName,
        long totalSeconds,
        Dictionary<string, long> categories,
        IReadOnlyList<UsageTopAppDto> topApps)
    {
        var now = Now();
        var cleanDeviceId = CleanText(deviceId, "unknown", 64);
        var cleanDeviceType = CleanText(deviceType, "windows", 24).ToLowerInvariant();
        var cleanDeviceName = CleanText(deviceName, cleanDeviceType, 64);

        var categoryJson = JsonSerializer.Serialize(categories, Json);
        var topAppsJson = JsonSerializer.Serialize(topApps, Json);

        using var connection = Open();
        using var transaction = connection.BeginTransaction();

        using (var command = connection.CreateCommand())
        {
            command.Transaction = transaction;
            command.CommandText = """
                INSERT INTO sync_usage_daily(
                    space_id, device_id, date, device_type, device_name,
                    total_seconds, category_json, top_apps_json, updated_at)
                VALUES (
                    $space, $device, $date, $type, $name,
                    $total, $cats, $apps, $updated)
                ON CONFLICT(space_id, device_id, date) DO UPDATE SET
                    device_type = excluded.device_type,
                    device_name = excluded.device_name,
                    total_seconds = excluded.total_seconds,
                    category_json = excluded.category_json,
                    top_apps_json = excluded.top_apps_json,
                    updated_at = excluded.updated_at
                """;
            command.Parameters.AddWithValue("$space", spaceId);
            command.Parameters.AddWithValue("$device", cleanDeviceId);
            command.Parameters.AddWithValue("$date", date);
            command.Parameters.AddWithValue("$type", cleanDeviceType);
            command.Parameters.AddWithValue("$name", cleanDeviceName);
            command.Parameters.AddWithValue("$total", totalSeconds);
            command.Parameters.AddWithValue("$cats", categoryJson);
            command.Parameters.AddWithValue("$apps", topAppsJson);
            command.Parameters.AddWithValue("$updated", now);
            command.ExecuteNonQuery();
        }

        UpsertDeviceInternal(connection, transaction, spaceId, cleanDeviceId, cleanDeviceType, cleanDeviceName, now);
        TouchSpaceInternal(connection, transaction, spaceId, now);
        transaction.Commit();
        return now;
    }

    public IReadOnlyList<UsageDailyEntry> GetUsageDaily(string spaceId, int days)
    {
        var clampedDays = Math.Clamp(days, 1, 90);
        // 留出 1 天时区余量，避免东半球（如 UTC+8）丢掉边界日期。
        var minDate = DateOnly.FromDateTime(DateTime.UtcNow).AddDays(-clampedDays).ToString("yyyy-MM-dd", CultureInfo.InvariantCulture);

        using var connection = Open();
        using var command = connection.CreateCommand();
        command.CommandText = """
            SELECT date, device_id, device_type, device_name, total_seconds, category_json, top_apps_json, updated_at
            FROM sync_usage_daily
            WHERE space_id = $space AND date >= $minDate
            ORDER BY date DESC, total_seconds DESC
            """;
        command.Parameters.AddWithValue("$space", spaceId);
        command.Parameters.AddWithValue("$minDate", minDate);

        var list = new List<UsageDailyEntry>();
        using var reader = command.ExecuteReader();
        while (reader.Read())
        {
            var categories = JsonSerializer.Deserialize<Dictionary<string, long>>(reader.GetString(5), Json)
                ?? new Dictionary<string, long>();
            var topApps = JsonSerializer.Deserialize<List<UsageTopAppDto>>(reader.GetString(6), Json)
                ?? new List<UsageTopAppDto>();
            list.Add(new UsageDailyEntry(
                reader.GetString(0),
                reader.GetString(1),
                reader.GetString(2),
                reader.GetString(3),
                reader.GetInt64(4),
                categories,
                topApps,
                reader.GetString(7)));
        }

        return list;
    }

    public IReadOnlyList<HeatmapDayEntry> GetHeatmap(string spaceId, int days)
    {
        var clampedDays = Math.Clamp(days, 7, 180);
        var minDate = DateOnly.FromDateTime(DateTime.UtcNow)
            .AddDays(-clampedDays)
            .ToString("yyyy-MM-dd", CultureInfo.InvariantCulture);

        var focusByDate = new Dictionary<string, long>(StringComparer.Ordinal);
        var studyByDate = new Dictionary<string, long>(StringComparer.Ordinal);
        var screenByDate = new Dictionary<string, long>(StringComparer.Ordinal);

        var focusBlob = GetBlob(spaceId, "focus_history");
        if (focusBlob is { Payload.ValueKind: JsonValueKind.Object })
        {
            var source = focusBlob.Payload.TryGetProperty("days", out var daysEl) && daysEl.ValueKind == JsonValueKind.Object
                ? daysEl
                : focusBlob.Payload;
            foreach (var prop in source.EnumerateObject())
            {
                if (!IsValidDate(prop.Name) || string.CompareOrdinal(prop.Name, minDate) < 0)
                {
                    continue;
                }

                if (prop.Value.ValueKind == JsonValueKind.Number && prop.Value.TryGetInt64(out var sec) && sec > 0)
                {
                    focusByDate[prop.Name] = Math.Min(sec, 86_400);
                }
            }
        }

        using var connection = Open();
        using var command = connection.CreateCommand();
        command.CommandText = """
            SELECT date, total_seconds, category_json
            FROM sync_usage_daily
            WHERE space_id = $space AND date >= $minDate
            ORDER BY date ASC
            """;
        command.Parameters.AddWithValue("$space", spaceId);
        command.Parameters.AddWithValue("$minDate", minDate);

        using var reader = command.ExecuteReader();
        while (reader.Read())
        {
            var date = reader.GetString(0);
            var total = Math.Max(0, reader.GetInt64(1));
            screenByDate[date] = screenByDate.GetValueOrDefault(date) + total;

            var categories = JsonSerializer.Deserialize<Dictionary<string, long>>(reader.GetString(2), Json);
            if (categories is not null)
            {
                long study = 0;
                foreach (var (cat, sec) in categories)
                {
                    if (StudyCategories.Contains(cat) && sec > 0)
                    {
                        study += sec;
                    }
                }

                if (study > 0)
                {
                    studyByDate[date] = studyByDate.GetValueOrDefault(date) + study;
                }
            }
        }

        var allDates = focusByDate.Keys
            .Concat(studyByDate.Keys)
            .Concat(screenByDate.Keys)
            .Distinct(StringComparer.Ordinal)
            .OrderBy(d => d, StringComparer.Ordinal);

        var entries = new List<HeatmapDayEntry>();
        foreach (var date in allDates)
        {
            var focusSec = focusByDate.GetValueOrDefault(date);
            var studySec = studyByDate.GetValueOrDefault(date);
            var screenSec = screenByDate.GetValueOrDefault(date);
            var scoreSec = focusSec > 0 ? focusSec : studySec;
            var level = scoreSec switch
            {
                <= 0 => 0,
                < 1800 => 1,
                < 5400 => 2,
                < 10800 => 3,
                _ => 4
            };
            entries.Add(new HeatmapDayEntry(date, focusSec, studySec, screenSec, level));
        }

        return entries;
    }

    private static void UpsertDeviceInternal(
        SqliteConnection connection,
        SqliteTransaction transaction,
        string spaceId,
        string deviceId,
        string? deviceType,
        string? deviceName,
        string now)
    {
        var cleanId = CleanText(deviceId, "unknown", 64);
        var cleanType = CleanText(deviceType, "windows", 24).ToLowerInvariant();
        var cleanName = CleanText(deviceName, cleanType, 64);

        using var command = connection.CreateCommand();
        command.Transaction = transaction;
        command.CommandText = """
            INSERT INTO sync_devices(space_id, device_id, device_type, device_name, last_seen_at)
            VALUES ($space, $device, $type, $name, $seen)
            ON CONFLICT(space_id, device_id) DO UPDATE SET
                device_type = excluded.device_type,
                device_name = excluded.device_name,
                last_seen_at = excluded.last_seen_at
            """;
        command.Parameters.AddWithValue("$space", spaceId);
        command.Parameters.AddWithValue("$device", cleanId);
        command.Parameters.AddWithValue("$type", cleanType);
        command.Parameters.AddWithValue("$name", cleanName);
        command.Parameters.AddWithValue("$seen", now);
        command.ExecuteNonQuery();
    }

    private static void TouchSpaceInternal(
        SqliteConnection connection,
        SqliteTransaction transaction,
        string spaceId,
        string now)
    {
        using var command = connection.CreateCommand();
        command.Transaction = transaction;
        command.CommandText = "UPDATE sync_spaces SET updated_at = $updated WHERE space_id = $space";
        command.Parameters.AddWithValue("$space", spaceId);
        command.Parameters.AddWithValue("$updated", now);
        command.ExecuteNonQuery();
    }

    private static string CleanText(string? value, string fallback, int maxLength)
    {
        var text = (value ?? string.Empty).Trim();
        if (text.Length == 0)
        {
            return fallback;
        }

        return text.Length <= maxLength ? text : text[..maxLength];
    }

    public int CountSpaces()
    {
        using var connection = Open();
        using var command = connection.CreateCommand();
        command.CommandText = "SELECT COUNT(*) FROM sync_spaces";
        return Convert.ToInt32(command.ExecuteScalar() ?? 0);
    }

    private static string Now() => DateTimeOffset.UtcNow.ToString("O");
}
