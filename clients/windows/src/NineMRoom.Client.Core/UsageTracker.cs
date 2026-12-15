using System.Globalization;

namespace NineMRoom.Client.Core;

public sealed record UsageSample(
    string AppId,
    string AppName,
    string Category);

public sealed class UsageTracker : IDisposable
{
    private const int FlushIntervalSeconds = 30;
    private static readonly TimeSpan IdlePauseThreshold = TimeSpan.FromMinutes(5);

    private readonly UsageDatabase _database;
    private readonly Func<UsageSample?> _sampleProvider;
    private readonly object _sync = new();
    private readonly Timer _timer;

    private ActiveSession? _active;
    private int _dirtySeconds;
    private bool _disposed;

    public UsageTracker(UsageDatabase database, Func<UsageSample?> sampleProvider)
    {
        _database = database;
        _sampleProvider = sampleProvider;
        _timer = new Timer(_ => Tick(), null, TimeSpan.FromSeconds(1), TimeSpan.FromSeconds(1));
    }

    public bool Enabled { get; set; } = true;

    public bool IsSessionLocked { get; set; }

    public UsageDatabase Database => _database;

    public event Action? Updated;

    public void Flush()
    {
        lock (_sync)
        {
            FlushLocked();
        }
    }

    public void PauseAndFlush()
    {
        lock (_sync)
        {
            FlushLocked();
            _active = null;
        }
    }

    private void Tick()
    {
        if (_disposed)
        {
            return;
        }

        if (!Enabled || IsSessionLocked || Native.IdleTime() >= IdlePauseThreshold)
        {
            PauseAndFlush();
            return;
        }

        UsageSample? sample;
        try
        {
            sample = _sampleProvider();
        }
        catch
        {
            return;
        }

        if (sample is null || string.IsNullOrWhiteSpace(sample.AppId))
        {
            return;
        }

        var nowOffset = DateTimeOffset.Now;
        var nowMs = nowOffset.ToUnixTimeMilliseconds();
        var today = nowOffset.ToString("yyyy-MM-dd", CultureInfo.InvariantCulture);
        var notified = false;

        lock (_sync)
        {
            if (_active is not null &&
                string.Equals(_active.Date, today, StringComparison.Ordinal) &&
                string.Equals(_active.AppId, sample.AppId, StringComparison.OrdinalIgnoreCase) &&
                string.Equals(_active.Category, sample.Category, StringComparison.OrdinalIgnoreCase))
            {
                _active.AppName = sample.AppName;
                _active.EndTs = nowMs;
                _active.DurationSec++;
                _dirtySeconds++;

                if (_dirtySeconds >= FlushIntervalSeconds)
                {
                    FlushLocked();
                    notified = true;
                }
            }
            else
            {
                FlushLocked();
                _active = new ActiveSession
                {
                    Date = today,
                    AppId = sample.AppId,
                    AppName = sample.AppName,
                    Category = string.IsNullOrWhiteSpace(sample.Category) ? "other" : sample.Category,
                    StartTs = nowMs,
                    EndTs = nowMs + 1000,
                    DurationSec = 1
                };
                _dirtySeconds = 1;
                FlushLocked();
                notified = true;
            }
        }

        if (notified)
        {
            Updated?.Invoke();
        }
    }

    private void FlushLocked()
    {
        if (_active is null || _dirtySeconds <= 0)
        {
            return;
        }

        try
        {
            _active.RowId = _database.UpsertSession(
                _active.RowId,
                _active.Date,
                _active.AppId,
                _active.AppName,
                _active.Category,
                _active.StartTs,
                _active.EndTs,
                _active.DurationSec);
            _dirtySeconds = 0;
        }
        catch
        {
            // 数据库写入偶发异常时不中断采集
        }
    }

    public void Dispose()
    {
        if (_disposed)
        {
            return;
        }

        _disposed = true;
        _timer.Dispose();
        PauseAndFlush();
    }

    private sealed class ActiveSession
    {
        public long RowId { get; set; }
        public required string Date { get; init; }
        public required string AppId { get; init; }
        public required string AppName { get; set; }
        public required string Category { get; init; }
        public long StartTs { get; init; }
        public long EndTs { get; set; }
        public long DurationSec { get; set; }
    }
}
