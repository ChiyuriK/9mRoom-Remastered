using System.Collections.ObjectModel;
using System.Globalization;
using System.IO;
using System.Windows;
using System.Windows.Media;
using System.Windows.Threading;
using Microsoft.Win32;
using NineMRoom.Client.Core;
using MediaBrush = System.Windows.Media.Brush;
using MediaColor = System.Windows.Media.Color;
using MediaColorConverter = System.Windows.Media.ColorConverter;
using SolidBrush = System.Windows.Media.SolidColorBrush;
using WpfApplication = System.Windows.Application;

namespace NineMRoom.Client.App;

public sealed record UsageCategorySegmentItem(
    string Name,
    string ToolTipText,
    double WidthWeight,
    MediaBrush Fill);

public sealed record UsageCategoryBarItem(
    string CategoryId,
    string Name,
    string DurationText,
    string PercentText,
    double Percent,
    MediaBrush AccentBrush);

public sealed record UsageAppBarItem(
    string AppId,
    string Name,
    string CategoryId,
    string CategoryName,
    string DurationText,
    double Percent,
    MediaBrush AccentBrush);

public sealed record UsageHeatmapCellItem(
    string Date,
    int Level,
    string ToolTipText,
    MediaBrush FillBrush);

public sealed record UsageHourBarItem(
    string HourLabel,
    double BarHeight,
    string ToolTipText,
    MediaBrush FillBrush);

public sealed record UsageDayBarItem(
    string Date,
    string Label,
    string DurationText,
    double Percent,
    MediaBrush BarBrush);

public sealed record UsageDeviceSummaryItem(
    string DeviceName,
    string DeviceTypeLabel,
    string DurationText,
    string UpdatedText);

public sealed class UsageViewModel : ObservableObject, IDisposable
{
    private readonly AppSettings _settings;
    private readonly Func<string> _serverBaseProvider;
    private readonly Func<string, string> _categoryNameResolver;
    private readonly Action<string, string, string>? _quickCategoryChange;
    private readonly Dispatcher _dispatcher;
    private readonly UsageDatabase _database;
    private readonly UsageTracker _tracker;
    private readonly DispatcherTimer _refreshTimer;
    private readonly DispatcherTimer _syncTimer;

    private IReadOnlyList<RemoteUsageDailyEntry> _remoteEntries = Array.Empty<RemoteUsageDailyEntry>();
    private IReadOnlyList<HeatmapDayEntry> _remoteHeatmap = Array.Empty<HeatmapDayEntry>();
    private bool _serverSupportsHeatmap = true;
    private string _selectedRange = "today";
    private string _syncKeyInput;
    private string _syncStatusText = "未绑定同步码";
    private bool _isSyncing;
    private string _totalDurationText = "0 分钟";
    private string _studyPercentText = "学习 0%";
    private string _localVsMergedHint = "本机数据";
    private string _topCategoryText = "-";
    private string _activeAppsText = "0 个应用";
    private string _trackingStatusText = "记录中";
    private bool _disposed;

    public UsageViewModel(
        AppSettings settings,
        Func<UsageSample?> sampleProvider,
        Func<string> serverBaseProvider,
        Func<string, string> categoryNameResolver,
        Func<string, string, (string AppName, string Category)>? reclassifier = null,
        Action<string, string, string>? quickCategoryChange = null)
    {
        _settings = settings;
        _serverBaseProvider = serverBaseProvider;
        _categoryNameResolver = categoryNameResolver;
        _quickCategoryChange = quickCategoryChange;
        _dispatcher = WpfApplication.Current.Dispatcher;

        var dbPath = Path.Combine(SettingsStore.GetDataDirectory(), "usage.db");
        _database = new UsageDatabase(dbPath);
        _database.PruneOlderThanDays(90);
        if (reclassifier is not null)
        {
            _database.ReclassifyOtherSessions(reclassifier);
        }

        _tracker = new UsageTracker(_database, sampleProvider)
        {
            Enabled = settings.UsageTrackingEnabled
        };
        _tracker.Updated += OnTrackerUpdated;

        _syncKeyInput = settings.SyncKey;
        if (HasSyncKey)
        {
            _syncStatusText = "已配置同步码，等待同步…";
        }

        SystemEvents.SessionSwitch += OnSessionSwitch;

        _refreshTimer = new DispatcherTimer { Interval = TimeSpan.FromSeconds(15) };
        _refreshTimer.Tick += (_, _) => Refresh();
        _refreshTimer.Start();

        _syncTimer = new DispatcherTimer { Interval = TimeSpan.FromMinutes(5) };
        _syncTimer.Tick += async (_, _) => await SyncNowAsync(silent: true);
        _syncTimer.Start();

        Refresh();
        if (HasSyncKey && _settings.SyncUsageEnabled)
        {
            _ = SyncNowAsync(silent: true);
        }
    }

    public ObservableCollection<UsageCategorySegmentItem> CategorySegments { get; } = new();
    public ObservableCollection<UsageCategoryBarItem> CategoryItems { get; } = new();
    public ObservableCollection<UsageAppBarItem> AppItems { get; } = new();
    public ObservableCollection<UsageHourBarItem> HourlyBars { get; } = new();
    public ObservableCollection<UsageDayBarItem> WeekDays { get; } = new();
    public ObservableCollection<UsageDeviceSummaryItem> DeviceItems { get; } = new();
    public ObservableCollection<UsageHeatmapCellItem> HeatmapCells { get; } = new();

    public void SetServerHeatmapCapability(bool supported) => _serverSupportsHeatmap = supported;

    public void QuickSetAppCategory(string appId, string appName, string categoryId)
    {
        if (string.IsNullOrWhiteSpace(appId) || string.IsNullOrWhiteSpace(categoryId))
        {
            return;
        }

        _database.UpdateAppCategory(appId, categoryId);
        _quickCategoryChange?.Invoke(appId, appName, categoryId);
        Refresh();
    }

    public UsageDatabase Database => _database;

    public bool UsageTrackingEnabled
    {
        get => _settings.UsageTrackingEnabled;
        set
        {
            if (_settings.UsageTrackingEnabled == value)
            {
                return;
            }

            _settings.UsageTrackingEnabled = value;
            _tracker.Enabled = value;
            if (!value)
            {
                _tracker.PauseAndFlush();
            }

            SettingsStore.Save(_settings);
            OnPropertyChanged();
            UpdateTrackingStatusText();
        }
    }

    public bool SyncUsageEnabled
    {
        get => _settings.SyncUsageEnabled;
        set
        {
            if (_settings.SyncUsageEnabled == value)
            {
                return;
            }

            _settings.SyncUsageEnabled = value;
            SettingsStore.Save(_settings);
            OnPropertyChanged();
            if (value && HasSyncKey)
            {
                _ = SyncNowAsync(silent: true);
            }
        }
    }

    public bool SyncTodosEnabled
    {
        get => _settings.SyncTodosEnabled;
        set
        {
            if (_settings.SyncTodosEnabled == value)
            {
                return;
            }

            _settings.SyncTodosEnabled = value;
            SettingsStore.Save(_settings);
            OnPropertyChanged();
            if (value && HasSyncKey && ManualSyncRequested is not null)
            {
                _ = ManualSyncRequested.Invoke();
            }
        }
    }

    public bool SyncCtdpEnabled
    {
        get => _settings.SyncCtdpEnabled;
        set
        {
            if (_settings.SyncCtdpEnabled == value)
            {
                return;
            }

            _settings.SyncCtdpEnabled = value;
            SettingsStore.Save(_settings);
            OnPropertyChanged();
            if (value && HasSyncKey && DisciplineSyncRequested is not null)
            {
                _ = DisciplineSyncRequested.Invoke();
            }
        }
    }

    public bool SyncRsipEnabled
    {
        get => _settings.SyncRsipEnabled;
        set
        {
            if (_settings.SyncRsipEnabled == value)
            {
                return;
            }

            _settings.SyncRsipEnabled = value;
            SettingsStore.Save(_settings);
            OnPropertyChanged();
            if (value && HasSyncKey && DisciplineSyncRequested is not null)
            {
                _ = DisciplineSyncRequested.Invoke();
            }
        }
    }

    public bool ShowMergedDevices
    {
        get => _settings.UsageShowMerged;
        set
        {
            if (_settings.UsageShowMerged == value)
            {
                return;
            }

            _settings.UsageShowMerged = value;
            SettingsStore.Save(_settings);
            OnPropertyChanged();
            Refresh();
        }
    }

    public string SelectedRange
    {
        get => _selectedRange;
        set
        {
            var next = value == "week" ? "week" : "today";
            if (_selectedRange == next)
            {
                return;
            }

            _selectedRange = next;
            OnPropertyChanged();
            OnPropertyChanged(nameof(IsTodayRange));
            Refresh();
        }
    }

    public bool IsTodayRange => _selectedRange == "today";

    public bool HasSyncKey => !string.IsNullOrWhiteSpace(_settings.SyncKey);

    public bool HasRemoteDevices => DeviceItems.Count > 0;

    public bool HasCategorySegments => CategorySegments.Count > 0;

    public string SyncServerInput
    {
        get => _settings.SyncServerBase;
        set
        {
            var next = (value ?? string.Empty).Trim();
            if (string.Equals(_settings.SyncServerBase, next, StringComparison.Ordinal))
            {
                return;
            }

            _settings.SyncServerBase = next;
            SettingsStore.Save(_settings);
            OnPropertyChanged();
        }
    }

    public string SyncKeyInput
    {
        get => _syncKeyInput;
        set => SetProperty(ref _syncKeyInput, value ?? string.Empty);
    }

    public string SyncStatusText
    {
        get => _syncStatusText;
        private set => SetProperty(ref _syncStatusText, value);
    }

    public bool IsSyncing
    {
        get => _isSyncing;
        private set => SetProperty(ref _isSyncing, value);
    }

    public string TotalDurationText
    {
        get => _totalDurationText;
        private set => SetProperty(ref _totalDurationText, value);
    }

    public string StudyPercentText
    {
        get => _studyPercentText;
        private set => SetProperty(ref _studyPercentText, value);
    }

    public MediaBrush HeatLegend0 => HeatmapBrush(0);
    public MediaBrush HeatLegend1 => HeatmapBrush(1);
    public MediaBrush HeatLegend2 => HeatmapBrush(2);
    public MediaBrush HeatLegend3 => HeatmapBrush(3);
    public MediaBrush HeatLegend4 => HeatmapBrush(4);

    public string LocalVsMergedHint
    {
        get => _localVsMergedHint;
        private set => SetProperty(ref _localVsMergedHint, value);
    }

    public string TopCategoryText
    {
        get => _topCategoryText;
        private set => SetProperty(ref _topCategoryText, value);
    }

    public string ActiveAppsText
    {
        get => _activeAppsText;
        private set => SetProperty(ref _activeAppsText, value);
    }

    public string TrackingStatusText
    {
        get => _trackingStatusText;
        private set => SetProperty(ref _trackingStatusText, value);
    }

    public void Refresh()
    {
        _tracker.Flush();
        UpdateTrackingStatusText();

        var today = DateOnly.FromDateTime(DateTime.Now);
        var todayKey = today.ToString("yyyy-MM-dd", CultureInfo.InvariantCulture);
        var weekStartKey = today.AddDays(-6).ToString("yyyy-MM-dd", CultureInfo.InvariantCulture);

        var localSummary = _selectedRange == "today"
            ? _database.GetDaySummary(todayKey, topAppLimit: 30)
            : _database.GetRangeSummary(weekStartKey, todayKey, topAppLimit: 30);

        var useMerged = HasSyncKey && ShowMergedDevices && _remoteEntries.Count > 0;
        var relevantRemote = useMerged
            ? _remoteEntries.Where(e =>
                !string.Equals(e.DeviceId, _settings.ClientId, StringComparison.Ordinal) &&
                (_selectedRange == "today"
                    ? string.Equals(e.Date, todayKey, StringComparison.Ordinal)
                    : string.CompareOrdinal(e.Date, weekStartKey) >= 0 && string.CompareOrdinal(e.Date, todayKey) <= 0))
                .ToArray()
            : Array.Empty<RemoteUsageDailyEntry>();

        long totalSeconds = localSummary.TotalSeconds;
        var categoryMap = localSummary.Categories.ToDictionary(c => c.Category, c => c.Seconds, StringComparer.OrdinalIgnoreCase);
        var appMap = localSummary.TopApps.ToDictionary(
            a => a.AppId,
            a => (a.Name, a.Category, a.Seconds),
            StringComparer.OrdinalIgnoreCase);

        foreach (var entry in relevantRemote)
        {
            totalSeconds += entry.TotalSeconds;
            foreach (var kv in entry.Categories)
            {
                categoryMap[kv.Key] = categoryMap.TryGetValue(kv.Key, out var cur) ? cur + kv.Value : kv.Value;
            }

            foreach (var app in entry.TopApps)
            {
                if (appMap.TryGetValue(app.AppId, out var cur))
                {
                    appMap[app.AppId] = (cur.Name, cur.Category, cur.Seconds + app.Seconds);
                }
                else
                {
                    appMap[app.AppId] = (app.Name, app.Category, app.Seconds);
                }
            }
        }

        TotalDurationText = FormatDuration(totalSeconds);
        long studyTotalSec = 0;
        foreach (var kv in categoryMap)
        {
            if (kv.Key.Equals("coding", StringComparison.OrdinalIgnoreCase) ||
                kv.Key.Equals("writing", StringComparison.OrdinalIgnoreCase) ||
                kv.Key.Equals("reading", StringComparison.OrdinalIgnoreCase) ||
                kv.Key.Equals("meeting", StringComparison.OrdinalIgnoreCase) ||
                kv.Key.Equals("study", StringComparison.OrdinalIgnoreCase))
            {
                studyTotalSec += kv.Value;
            }
        }
        var studyPct = totalSeconds > 0 ? (int)Math.Round(studyTotalSec * 100.0 / totalSeconds) : 0;
        StudyPercentText = $"专注 {FormatDuration(studyTotalSec)}（{studyPct}%）";
        OnPropertyChanged(nameof(HeatLegend0));
        OnPropertyChanged(nameof(HeatLegend1));
        OnPropertyChanged(nameof(HeatLegend2));
        OnPropertyChanged(nameof(HeatLegend3));
        OnPropertyChanged(nameof(HeatLegend4));
        LocalVsMergedHint = relevantRemote.Length > 0
            ? $"已合并 {relevantRemote.Select(r => r.DeviceId).Distinct().Count() + 1} 台设备（本机 {FormatDuration(localSummary.TotalSeconds)}）"
            : (HasSyncKey ? "仅本机有记录" : "本机数据");

        var sortedCats = categoryMap
            .Where(kv => kv.Value > 0)
            .OrderByDescending(kv => kv.Value)
            .ToArray();

        TopCategoryText = sortedCats.Length > 0
            ? $"{_categoryNameResolver(sortedCats[0].Key)}（{FormatDuration(sortedCats[0].Value)}）"
            : "暂无记录";

        CategoryItems.Clear();
        CategorySegments.Clear();
        foreach (var kv in sortedCats)
        {
            var pct = totalSeconds > 0 ? kv.Value * 100.0 / totalSeconds : 0;
            var label = _categoryNameResolver(kv.Key);
            var brush = CategoryBrush(kv.Key);
            CategoryItems.Add(new UsageCategoryBarItem(
                kv.Key,
                label,
                FormatDuration(kv.Value),
                $"{pct:0.#}%",
                Math.Clamp(pct, 0, 100),
                brush));

            if (pct >= 1.5)
            {
                CategorySegments.Add(new UsageCategorySegmentItem(
                    label,
                    $"{label} {FormatDuration(kv.Value)} ({pct:0.#}%)",
                    Math.Max(12, pct * 4.0),
                    brush));
            }
        }
        OnPropertyChanged(nameof(HasCategorySegments));

        var sortedApps = appMap
            .Where(kv => kv.Value.Seconds > 0)
            .OrderByDescending(kv => kv.Value.Seconds)
            .Take(15)
            .ToArray();

        ActiveAppsText = $"{appMap.Count} 个应用";
        AppItems.Clear();
        var maxAppSec = sortedApps.Length > 0 ? sortedApps[0].Value.Seconds : 1;
        foreach (var kv in sortedApps)
        {
            AppItems.Add(new UsageAppBarItem(
                kv.Key,
                kv.Value.Name,
                kv.Value.Category,
                _categoryNameResolver(kv.Value.Category),
                FormatDuration(kv.Value.Seconds),
                Math.Clamp(kv.Value.Seconds * 100.0 / Math.Max(1, maxAppSec), 0, 100),
                CategoryBrush(kv.Value.Category)));
        }

        // 近 90 天专注热力图（本机 + 云端聚合）
        HeatmapCells.Clear();
        var local91 = _database.GetDailyStudyTotals(today, 91);
        var remoteHeatMap = (useMerged && _remoteHeatmap.Count > 0)
            ? _remoteHeatmap.ToDictionary(h => h.Date, StringComparer.Ordinal)
            : new Dictionary<string, HeatmapDayEntry>(StringComparer.Ordinal);
        foreach (var (dateKey, localTot, localStudy) in local91)
        {
            long studySec = localStudy;
            long totalSec = localTot;
            if (remoteHeatMap.TryGetValue(dateKey, out var remoteDay))
            {
                studySec = Math.Max(studySec, remoteDay.StudySeconds);
                totalSec = Math.Max(totalSec, remoteDay.TotalSeconds);
            }

            var lvl = studySec switch
            {
                <= 0 => 0,
                < 1800 => 1,
                < 5400 => 2,
                < 10800 => 3,
                _ => 4
            };
            var tip = studySec > 0
                ? $"{dateKey}  专注 {FormatDuration(studySec)}（总计 {FormatDuration(totalSec)}）"
                : totalSec > 0
                    ? $"{dateKey}  专注 0 分钟（屏幕总计 {FormatDuration(totalSec)}）"
                    : $"{dateKey}  无使用记录";
            HeatmapCells.Add(new UsageHeatmapCellItem(dateKey, lvl, tip, HeatmapBrush(lvl)));
        }

        // 24 小时分布（本机当日）
        HourlyBars.Clear();
        var maxHourSec = Math.Max(60L, localSummary.HourlySeconds.Max());
        for (var hour = 0; hour < 24; hour++)
        {
            var sec = localSummary.HourlySeconds[hour];
            var height = sec <= 0 ? 4.0 : Math.Max(8.0, sec * 76.0 / maxHourSec);
            HourlyBars.Add(new UsageHourBarItem(
                hour % 3 == 0 ? $"{hour:00}" : string.Empty,
                height,
                $"{hour:00}:00–{hour:00}:59  {FormatDuration(sec)}",
                HourIntensityBrush(sec)));
        }

        // 近 7 天趋势（四档活跃度色阶）
        var localDays = _database.GetDailyTotals(today, 7);
        var remoteByDate = useMerged
            ? _remoteEntries
                .Where(e => !string.Equals(e.DeviceId, _settings.ClientId, StringComparison.Ordinal))
                .GroupBy(e => e.Date, StringComparer.Ordinal)
                .ToDictionary(g => g.Key, g => g.Sum(x => x.TotalSeconds), StringComparer.Ordinal)
            : new Dictionary<string, long>(StringComparer.Ordinal);

        var mergedDayTotals = localDays
            .Select(d => new UsageDayTotal(
                d.Date,
                d.TotalSeconds + (remoteByDate.TryGetValue(d.Date, out var extra) ? extra : 0)))
            .ToArray();

        var maxDaySec = Math.Max(60L, mergedDayTotals.Max(d => d.TotalSeconds));
        WeekDays.Clear();
        foreach (var day in mergedDayTotals.Reverse())
        {
            var label = FormatDayLabel(day.Date, todayKey);
            var ratio = Math.Clamp(day.TotalSeconds * 100.0 / maxDaySec, 0, 100);
            WeekDays.Add(new UsageDayBarItem(
                day.Date,
                label,
                FormatDuration(day.TotalSeconds),
                ratio,
                DayIntensityBrush(ratio, day.TotalSeconds)));
        }

        // 多设备明细
        DeviceItems.Clear();
        if (HasSyncKey)
        {
            var localDeviceSec = localSummary.TotalSeconds;
            DeviceItems.Add(new UsageDeviceSummaryItem(
                $"{Environment.MachineName}（本机）",
                "Windows",
                FormatDuration(localDeviceSec),
                "本地实时"));

            var groupedOther = _remoteEntries
                .Where(e => !string.Equals(e.DeviceId, _settings.ClientId, StringComparison.Ordinal) &&
                            (_selectedRange == "today"
                                ? string.Equals(e.Date, todayKey, StringComparison.Ordinal)
                                : string.CompareOrdinal(e.Date, weekStartKey) >= 0 && string.CompareOrdinal(e.Date, todayKey) <= 0))
                .GroupBy(e => e.DeviceId, StringComparer.Ordinal);

            foreach (var group in groupedOther)
            {
                var latest = group.OrderByDescending(g => g.UpdatedAt).First();
                var sum = group.Sum(g => g.TotalSeconds);
                var typeLabel = latest.DeviceType.Equals("android", StringComparison.OrdinalIgnoreCase)
                    ? "Android"
                    : "Windows";
                DeviceItems.Add(new UsageDeviceSummaryItem(
                    string.IsNullOrWhiteSpace(latest.DeviceName) ? latest.DeviceId : latest.DeviceName,
                    typeLabel,
                    FormatDuration(sum),
                    FormatUpdatedTime(latest.UpdatedAt)));
            }
        }

        OnPropertyChanged(nameof(HasRemoteDevices));
    }

    public event Action<string>? SyncKeyChanged;
    public event Func<Task>? ManualSyncRequested;
    public event Func<Task>? DisciplineSyncRequested;

    public async Task<string> GenerateSyncKeyAsync()
    {
        if (IsSyncing)
        {
            return string.Empty;
        }

        IsSyncing = true;
        SyncStatusText = "正在向服务器申请同步码…";
        try
        {
            var (syncKey, _) = await SyncClient.CreateSpaceAsync(
                _serverBaseProvider(),
                _settings.ClientId,
                "windows",
                Environment.MachineName);

            _settings.SyncKey = syncKey;
            SyncKeyInput = syncKey;
            SettingsStore.Save(_settings);
            OnPropertyChanged(nameof(HasSyncKey));
            SyncStatusText = "已生成并绑定同步码";
            SyncKeyChanged?.Invoke(syncKey);
            await SyncNowCoreAsync();
            return syncKey;
        }
        catch (Exception ex)
        {
            SyncStatusText = $"生成同步码失败：{ex.Message}";
            return string.Empty;
        }
        finally
        {
            IsSyncing = false;
        }
    }

    public async Task<bool> BindSyncKeyAsync()
    {
        var key = SyncKeyInput.Trim();
        if (string.IsNullOrWhiteSpace(key))
        {
            SyncStatusText = "请先粘贴同步码（9mr_ 开头）";
            return false;
        }

        if (IsSyncing)
        {
            return false;
        }

        IsSyncing = true;
        SyncStatusText = "正在校验同步码…";
        try
        {
            var overview = await SyncClient.GetSpaceOverviewAsync(_serverBaseProvider(), key);
            if (overview is null || !overview.Valid)
            {
                SyncStatusText = "同步码无效或不属于当前服务器";
                return false;
            }

            _settings.SyncKey = key;
            SettingsStore.Save(_settings);
            OnPropertyChanged(nameof(HasSyncKey));
            SyncKeyChanged?.Invoke(key);
            await SyncNowCoreAsync();
            return true;
        }
        catch (Exception ex)
        {
            SyncStatusText = $"绑定失败：{ex.Message}";
            return false;
        }
        finally
        {
            IsSyncing = false;
        }
    }

    public void UnbindSyncKey()
    {
        _settings.SyncKey = string.Empty;
        SyncKeyInput = string.Empty;
        _remoteEntries = Array.Empty<RemoteUsageDailyEntry>();
        SettingsStore.Save(_settings);
        OnPropertyChanged(nameof(HasSyncKey));
        SyncKeyChanged?.Invoke(string.Empty);
        SyncStatusText = "已解绑同步码（纯本地模式）";
        Refresh();
    }

    public async Task SyncNowAsync(bool silent = false)
    {
        if (!HasSyncKey || !_settings.SyncUsageEnabled || IsSyncing)
        {
            return;
        }

        IsSyncing = true;
        if (!silent)
        {
            SyncStatusText = "正在同步多端屏幕时间…";
        }

        try
        {
            await SyncNowCoreAsync();
            if (!silent && ManualSyncRequested is not null)
            {
                await ManualSyncRequested.Invoke();
            }
        }
        catch (Exception ex)
        {
            SyncStatusText = $"同步失败：{ex.Message}";
        }
        finally
        {
            IsSyncing = false;
        }
    }

    private async Task SyncNowCoreAsync()
    {
        _tracker.Flush();
        var todayKey = DateOnly.FromDateTime(DateTime.Now).ToString("yyyy-MM-dd", CultureInfo.InvariantCulture);
        var todaySummary = _database.GetDaySummary(todayKey, topAppLimit: 30);
        var serverBase = _serverBaseProvider();
        var key = _settings.SyncKey.Trim();

        await SyncClient.PutUsageDailyAsync(
            serverBase,
            key,
            todayKey,
            _settings.ClientId,
            "windows",
            Environment.MachineName,
            todaySummary);

        var entries = await SyncClient.GetUsageDailyAsync(serverBase, key, days: 7);
        var overview = await SyncClient.GetSpaceOverviewAsync(serverBase, key);
        _remoteEntries = entries;

        if (_serverSupportsHeatmap)
        {
            try
            {
                _remoteHeatmap = await SyncClient.GetHeatmapAsync(serverBase, key, days: 90);
            }
            catch
            {
                // 旧服务端降级静默跳过
            }
        }

        var deviceCount = overview?.Devices.Count ?? 1;
        SyncStatusText = $"已同步  {deviceCount} 台设备  {DateTime.Now:HH:mm:ss}";
        Refresh();
    }

    private void OnTrackerUpdated()
    {
        if (_disposed)
        {
            return;
        }

        _dispatcher.BeginInvoke(Refresh);
    }

    private void OnSessionSwitch(object sender, SessionSwitchEventArgs e)
    {
        if (e.Reason == SessionSwitchReason.SessionLock)
        {
            _tracker.IsSessionLocked = true;
            _tracker.PauseAndFlush();
        }
        else if (e.Reason == SessionSwitchReason.SessionUnlock)
        {
            _tracker.IsSessionLocked = false;
        }

        _dispatcher.BeginInvoke(UpdateTrackingStatusText);
    }

    private void UpdateTrackingStatusText()
    {
        if (!_settings.UsageTrackingEnabled)
        {
            TrackingStatusText = "已关闭";
        }
        else if (_tracker.IsSessionLocked)
        {
            TrackingStatusText = "锁屏暂停";
        }
        else
        {
            TrackingStatusText = "记录中";
        }
    }

    private static MediaBrush CategoryBrush(string categoryId)
    {
        var hex = (categoryId ?? string.Empty).Trim().ToLowerInvariant() switch
        {
            "coding" => "#4F8CFF",
            "writing" => "#34C77B",
            "reading" => "#26B8B8",
            "meeting" => "#9A6BFF",
            "media" => "#FF6B6B",
            "game" => "#E85285",
            "browsing" => "#F5B82E",
            "social" => "#38BDF8",
            "life" => "#FB923C",
            _ => "#8B95A5"
        };
        return FreezeBrush(hex);
    }

    private static MediaBrush HourIntensityBrush(long seconds)
    {
        if (seconds <= 0)
        {
            return FreezeBrush("#33415555");
        }

        if (seconds < 15 * 60)
        {
            return FreezeBrush("#60A5FA");
        }

        if (seconds < 35 * 60)
        {
            return FreezeBrush("#4F8CFF");
        }

        if (seconds < 50 * 60)
        {
            return FreezeBrush("#8B5CF6");
        }

        return FreezeBrush("#FF785A");
    }

    private static MediaBrush DayIntensityBrush(double ratio, long seconds)
    {
        if (seconds <= 0)
        {
            return FreezeBrush("#475569");
        }

        if (ratio < 30)
        {
            return FreezeBrush("#38BDF8");
        }

        if (ratio < 60)
        {
            return FreezeBrush("#4F8CFF");
        }

        if (ratio < 85)
        {
            return FreezeBrush("#8B5CF6");
        }

        return FreezeBrush("#FF785A");
    }

    private static MediaBrush FreezeBrush(string hex)
    {
        var brush = new SolidBrush((MediaColor)MediaColorConverter.ConvertFromString(hex));
        brush.Freeze();
        return brush;
    }

    private static string FormatDuration(long seconds)
    {
        if (seconds <= 0)
        {
            return "0 分钟";
        }

        if (seconds < 60)
        {
            return $"{seconds} 秒";
        }

        var hours = seconds / 3600;
        var minutes = (seconds % 3600) / 60;
        if (hours > 0)
        {
            return minutes > 0 ? $"{hours} 小时 {minutes} 分" : $"{hours} 小时";
        }

        return $"{minutes} 分钟";
    }

    private static string FormatDayLabel(string date, string todayKey)
    {
        if (string.Equals(date, todayKey, StringComparison.Ordinal))
        {
            return "今天";
        }

        if (DateOnly.TryParseExact(date, "yyyy-MM-dd", CultureInfo.InvariantCulture, DateTimeStyles.None, out var parsed))
        {
            var yesterday = DateOnly.FromDateTime(DateTime.Now).AddDays(-1);
            if (parsed == yesterday)
            {
                return "昨天";
            }

            return $"{parsed:MM-dd}";
        }

        return date;
    }

    private static string FormatUpdatedTime(string iso)
    {
        if (DateTimeOffset.TryParse(iso, CultureInfo.InvariantCulture, DateTimeStyles.RoundtripKind, out var dto))
        {
            return $"更新于 {dto.ToLocalTime():HH:mm}";
        }

        return string.Empty;
    }

    private static MediaBrush HeatmapBrush(int level)
    {
        var key = Math.Clamp(level, 0, 4) switch
        {
            1 => "BrushHeat1",
            2 => "BrushHeat2",
            3 => "BrushHeat3",
            4 => "BrushHeat4",
            _ => "BrushHeat0"
        };
        if (WpfApplication.Current?.TryFindResource(key) is MediaBrush found)
        {
            return found;
        }

        var fallback = new SolidBrush(MediaColor.FromRgb(0xD2, 0x4B, 0x7E));
        fallback.Freeze();
        return fallback;
    }

    public void Dispose()
    {
        if (_disposed)
        {
            return;
        }

        _disposed = true;
        SystemEvents.SessionSwitch -= OnSessionSwitch;
        _refreshTimer.Stop();
        _syncTimer.Stop();
        _tracker.Updated -= OnTrackerUpdated;
        _tracker.Dispose();
    }
}
