using System.Globalization;
using Microsoft.Data.Sqlite;

namespace NineMRoom.Client.Core;

public sealed record UsageSessionRecord(
    long Id,
    string Date,
    string AppId,
    string AppName,
    string Category,
    long StartTs,
    long EndTs,
    long DurationSec);

public sealed record UsageCategorySummary(
    string Category,
    long Seconds);

public sealed record UsageAppSummary(
    string AppId,
    string Name,
    string Category,
    long Seconds);

public sealed record UsageDaySummary(
    string Date,
    long TotalSeconds,
    IReadOnlyList<UsageCategorySummary> Categories,
    IReadOnlyList<UsageAppSummary> TopApps,
    long[] HourlySeconds);

public sealed record UsageDayTotal(
    string Date,
    long TotalSeconds);

public sealed class UsageDatabase
{
    private readonly string _connectionString;
    private readonly object _sync = new();

    public UsageDatabase(string path)
    {
        var directory = Path.GetDirectoryName(path);
        if (!string.IsNullOrEmpty(directory))
        {
            Directory.CreateDirectory(directory);
        }

        _connectionString = new SqliteConnectionStringBuilder
        {
            DataSource = path,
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
        lock (_sync)
        {
            using var connection = Open();
            using var command = connection.CreateCommand();
            command.CommandText = """
                PRAGMA journal_mode=WAL;

                CREATE TABLE IF NOT EXISTS usage_sessions (
                    id INTEGER PRIMARY KEY AUTOINCREMENT,
                    date TEXT NOT NULL,
                    app_id TEXT NOT NULL,
                    app_name TEXT NOT NULL,
                    category TEXT NOT NULL,
                    start_ts INTEGER NOT NULL,
                    end_ts INTEGER NOT NULL,
                    duration_sec INTEGER NOT NULL
                );

                CREATE INDEX IF NOT EXISTS idx_usage_sessions_date
                    ON usage_sessions(date);

                CREATE INDEX IF NOT EXISTS idx_usage_sessions_start
                    ON usage_sessions(start_ts);
                """;
            command.ExecuteNonQuery();
        }
    }

    public long UpsertSession(
        long existingId,
        string date,
        string appId,
        string appName,
        string category,
        long startTs,
        long endTs,
        long durationSec)
    {
        if (durationSec <= 0)
        {
            return existingId;
        }

        lock (_sync)
        {
            using var connection = Open();
            if (existingId > 0)
            {
                using var update = connection.CreateCommand();
                update.CommandText = """
                    UPDATE usage_sessions
                    SET app_name = $name,
                        category = $cat,
                        end_ts = $endTs,
                        duration_sec = $dur
                    WHERE id = $id
                    """;
                update.Parameters.AddWithValue("$name", appName);
                update.Parameters.AddWithValue("$cat", category);
                update.Parameters.AddWithValue("$endTs", endTs);
                update.Parameters.AddWithValue("$dur", durationSec);
                update.Parameters.AddWithValue("$id", existingId);
                if (update.ExecuteNonQuery() > 0)
                {
                    return existingId;
                }
            }

            using var insert = connection.CreateCommand();
            insert.CommandText = """
                INSERT INTO usage_sessions(date, app_id, app_name, category, start_ts, end_ts, duration_sec)
                VALUES ($date, $appId, $name, $cat, $startTs, $endTs, $dur);
                SELECT last_insert_rowid();
                """;
            insert.Parameters.AddWithValue("$date", date);
            insert.Parameters.AddWithValue("$appId", appId);
            insert.Parameters.AddWithValue("$name", appName);
            insert.Parameters.AddWithValue("$cat", category);
            insert.Parameters.AddWithValue("$startTs", startTs);
            insert.Parameters.AddWithValue("$endTs", endTs);
            insert.Parameters.AddWithValue("$dur", durationSec);
            return Convert.ToInt64(insert.ExecuteScalar(), CultureInfo.InvariantCulture);
        }
    }

    public IReadOnlyList<UsageSessionRecord> GetSessionsForDate(string date)
    {
        lock (_sync)
        {
            using var connection = Open();
            using var command = connection.CreateCommand();
            command.CommandText = """
                SELECT id, date, app_id, app_name, category, start_ts, end_ts, duration_sec
                FROM usage_sessions
                WHERE date = $date
                ORDER BY start_ts ASC
                """;
            command.Parameters.AddWithValue("$date", date);

            var list = new List<UsageSessionRecord>();
            using var reader = command.ExecuteReader();
            while (reader.Read())
            {
                list.Add(new UsageSessionRecord(
                    reader.GetInt64(0),
                    reader.GetString(1),
                    reader.GetString(2),
                    reader.GetString(3),
                    reader.GetString(4),
                    reader.GetInt64(5),
                    reader.GetInt64(6),
                    reader.GetInt64(7)));
            }

            return list;
        }
    }

    public UsageDaySummary GetDaySummary(string date, int topAppLimit = 30)
    {
        var sessions = GetSessionsForDate(date);
        return BuildSummary(date, sessions, topAppLimit);
    }

    public UsageDaySummary GetRangeSummary(string startDate, string endDate, int topAppLimit = 30)
    {
        var sessions = new List<UsageSessionRecord>();
        lock (_sync)
        {
            using var connection = Open();
            using var command = connection.CreateCommand();
            command.CommandText = """
                SELECT id, date, app_id, app_name, category, start_ts, end_ts, duration_sec
                FROM usage_sessions
                WHERE date >= $start AND date <= $end
                ORDER BY start_ts ASC
                """;
            command.Parameters.AddWithValue("$start", startDate);
            command.Parameters.AddWithValue("$end", endDate);

            using var reader = command.ExecuteReader();
            while (reader.Read())
            {
                sessions.Add(new UsageSessionRecord(
                    reader.GetInt64(0),
                    reader.GetString(1),
                    reader.GetString(2),
                    reader.GetString(3),
                    reader.GetString(4),
                    reader.GetInt64(5),
                    reader.GetInt64(6),
                    reader.GetInt64(7)));
            }
        }

        return BuildSummary($"{startDate}..{endDate}", sessions, topAppLimit);
    }

    public IReadOnlyList<UsageDayTotal> GetDailyTotals(DateOnly endDate, int days = 7)
    {
        var clamped = Math.Clamp(days, 1, 91);
        var startDate = endDate.AddDays(-(clamped - 1));
        var map = new Dictionary<string, long>(StringComparer.Ordinal);

        lock (_sync)
        {
            using var connection = Open();
            using var command = connection.CreateCommand();
            command.CommandText = """
                SELECT date, SUM(duration_sec)
                FROM usage_sessions
                WHERE date >= $start AND date <= $end
                GROUP BY date
                """;
            command.Parameters.AddWithValue("$start", startDate.ToString("yyyy-MM-dd", CultureInfo.InvariantCulture));
            command.Parameters.AddWithValue("$end", endDate.ToString("yyyy-MM-dd", CultureInfo.InvariantCulture));

            using var reader = command.ExecuteReader();
            while (reader.Read())
            {
                map[reader.GetString(0)] = reader.IsDBNull(1) ? 0 : reader.GetInt64(1);
            }
        }

        var result = new List<UsageDayTotal>(clamped);
        for (var i = 0; i < clamped; i++)
        {
            var key = startDate.AddDays(i).ToString("yyyy-MM-dd", CultureInfo.InvariantCulture);
            result.Add(new UsageDayTotal(key, map.TryGetValue(key, out var sec) ? sec : 0));
        }

        return result;
    }

    public IReadOnlyList<(string Date, long TotalSeconds, long StudySeconds)> GetDailyStudyTotals(DateOnly endDate, int days = 90)
    {
        var clamped = Math.Clamp(days, 7, 91);
        var startDate = endDate.AddDays(-(clamped - 1));
        var map = new Dictionary<string, (long Total, long Study)>(StringComparer.Ordinal);

        lock (_sync)
        {
            using var connection = Open();
            using var command = connection.CreateCommand();
            command.CommandText = """
                SELECT date,
                       SUM(duration_sec) AS total_sec,
                       SUM(CASE WHEN LOWER(category) IN ('coding', 'writing', 'reading', 'meeting', 'study') THEN duration_sec ELSE 0 END) AS study_sec
                FROM usage_sessions
                WHERE date >= $start AND date <= $end
                GROUP BY date
                """;
            command.Parameters.AddWithValue("$start", startDate.ToString("yyyy-MM-dd", CultureInfo.InvariantCulture));
            command.Parameters.AddWithValue("$end", endDate.ToString("yyyy-MM-dd", CultureInfo.InvariantCulture));

            using var reader = command.ExecuteReader();
            while (reader.Read())
            {
                var d = reader.GetString(0);
                var t = reader.IsDBNull(1) ? 0L : reader.GetInt64(1);
                var s = reader.IsDBNull(2) ? 0L : reader.GetInt64(2);
                map[d] = (t, s);
            }
        }

        var result = new List<(string, long, long)>(clamped);
        for (var i = 0; i < clamped; i++)
        {
            var key = startDate.AddDays(i).ToString("yyyy-MM-dd", CultureInfo.InvariantCulture);
            var entry = map.TryGetValue(key, out var v) ? v : (Total: 0L, Study: 0L);
            result.Add((key, entry.Item1, entry.Item2));
        }

        return result;
    }

    public void UpdateAppCategory(string appId, string category)
    {
        if (string.IsNullOrWhiteSpace(appId) || string.IsNullOrWhiteSpace(category))
        {
            return;
        }

        lock (_sync)
        {
            using var connection = Open();
            using var command = connection.CreateCommand();
            command.CommandText = "UPDATE usage_sessions SET category = $cat WHERE LOWER(app_id) = LOWER($appId)";
            command.Parameters.AddWithValue("$cat", category.Trim());
            command.Parameters.AddWithValue("$appId", appId.Trim());
            command.ExecuteNonQuery();
        }
    }

    public long QueryRangeSeconds(long startTs, long endTs, Func<UsageSessionRecord, bool> predicate)
    {
        if (endTs <= startTs)
        {
            return 0;
        }

        long total = 0;
        lock (_sync)
        {
            using var connection = Open();
            using var command = connection.CreateCommand();
            command.CommandText = """
                SELECT id, date, app_id, app_name, category, start_ts, end_ts, duration_sec
                FROM usage_sessions
                WHERE end_ts >= $start AND start_ts <= $end
                """;
            command.Parameters.AddWithValue("$start", startTs);
            command.Parameters.AddWithValue("$end", endTs);

            using var reader = command.ExecuteReader();
            while (reader.Read())
            {
                var record = new UsageSessionRecord(
                    reader.GetInt64(0),
                    reader.GetString(1),
                    reader.GetString(2),
                    reader.GetString(3),
                    reader.GetString(4),
                    reader.GetInt64(5),
                    reader.GetInt64(6),
                    reader.GetInt64(7));
                if (!predicate(record))
                {
                    continue;
                }

                var overlapStart = Math.Max(startTs, record.StartTs);
                var overlapEnd = Math.Min(endTs, record.EndTs);
                if (overlapEnd > overlapStart)
                {
                    total += Math.Min(record.DurationSec, (overlapEnd - overlapStart + 500) / 1000);
                }
            }
        }

        return total;
    }

    public void PruneOlderThanDays(int keepDays = 90)
    {
        var cutoff = DateOnly.FromDateTime(DateTime.Now).AddDays(-Math.Max(7, keepDays))
            .ToString("yyyy-MM-dd", CultureInfo.InvariantCulture);
        lock (_sync)
        {
            using var connection = Open();
            using var command = connection.CreateCommand();
            command.CommandText = "DELETE FROM usage_sessions WHERE date < $cutoff";
            command.Parameters.AddWithValue("$cutoff", cutoff);
            command.ExecuteNonQuery();
        }
    }

    public int ReclassifyOtherSessions(Func<string, string, (string AppName, string Category)> resolver)
    {
        lock (_sync)
        {
            using var connection = Open();
            var distinctApps = new List<(string AppId, string AppName)>();
            using (var query = connection.CreateCommand())
            {
                query.CommandText = """
                    SELECT DISTINCT app_id, app_name
                    FROM usage_sessions
                    WHERE category = 'other'
                    """;
                using var reader = query.ExecuteReader();
                while (reader.Read())
                {
                    distinctApps.Add((reader.GetString(0), reader.GetString(1)));
                }
            }

            if (distinctApps.Count == 0)
            {
                return 0;
            }

            var updated = 0;
            using var transaction = connection.BeginTransaction();
            foreach (var (appId, appName) in distinctApps)
            {
                var (resolvedName, resolvedCategory) = resolver(appId, appName);
                if (string.IsNullOrWhiteSpace(resolvedCategory) ||
                    string.Equals(resolvedCategory, "other", StringComparison.OrdinalIgnoreCase))
                {
                    continue;
                }

                using var update = connection.CreateCommand();
                update.Transaction = transaction;
                update.CommandText = """
                    UPDATE usage_sessions
                    SET category = $cat, app_name = $name
                    WHERE app_id = $appId AND category = 'other'
                    """;
                update.Parameters.AddWithValue("$cat", resolvedCategory);
                update.Parameters.AddWithValue("$name", string.IsNullOrWhiteSpace(resolvedName) ? appName : resolvedName);
                update.Parameters.AddWithValue("$appId", appId);
                updated += update.ExecuteNonQuery();
            }

            transaction.Commit();
            return updated;
        }
    }

    private static UsageDaySummary BuildSummary(string label, IReadOnlyList<UsageSessionRecord> sessions, int topAppLimit)
    {
        long total = 0;
        var categories = new Dictionary<string, long>(StringComparer.OrdinalIgnoreCase);
        var apps = new Dictionary<string, (string Name, string Category, long Seconds)>(StringComparer.OrdinalIgnoreCase);
        var hourly = new long[24];

        foreach (var session in sessions)
        {
            if (session.DurationSec <= 0)
            {
                continue;
            }

            total += session.DurationSec;

            var cat = string.IsNullOrWhiteSpace(session.Category) ? "other" : session.Category;
            categories[cat] = categories.TryGetValue(cat, out var prevCat) ? prevCat + session.DurationSec : session.DurationSec;

            if (apps.TryGetValue(session.AppId, out var prevApp))
            {
                apps[session.AppId] = (session.AppName, cat, prevApp.Seconds + session.DurationSec);
            }
            else
            {
                apps[session.AppId] = (session.AppName, cat, session.DurationSec);
            }

            DistributeHourly(hourly, session.StartTs, session.DurationSec);
        }

        var sortedCats = categories
            .Select(kv => new UsageCategorySummary(kv.Key, kv.Value))
            .OrderByDescending(c => c.Seconds)
            .ToArray();

        var sortedApps = apps
            .Select(kv => new UsageAppSummary(kv.Key, kv.Value.Name, kv.Value.Category, kv.Value.Seconds))
            .OrderByDescending(a => a.Seconds)
            .Take(Math.Max(1, topAppLimit))
            .ToArray();

        return new UsageDaySummary(label, total, sortedCats, sortedApps, hourly);
    }

    private static void DistributeHourly(long[] hourly, long startTs, long durationSec)
    {
        var cursor = DateTimeOffset.FromUnixTimeMilliseconds(startTs).ToLocalTime();
        var remaining = durationSec;
        while (remaining > 0)
        {
            var hour = cursor.Hour;
            var nextHour = new DateTimeOffset(
                cursor.Year, cursor.Month, cursor.Day, cursor.Hour, 0, 0, cursor.Offset).AddHours(1);
            var secsInHour = Math.Max(1L, (long)Math.Ceiling((nextHour - cursor).TotalSeconds));
            var take = Math.Min(remaining, secsInHour);
            hourly[hour] += take;
            remaining -= take;
            cursor = cursor.AddSeconds(take);
        }
    }
}
