using System.Collections.ObjectModel;
using System.Globalization;
using System.IO;
using System.Windows;
using System.Windows.Media;
using System.Windows.Threading;
using NineMRoom.Client.App.Controls;
using NineMRoom.Client.Core;
using MediaBrush = System.Windows.Media.Brush;
using MediaColor = System.Windows.Media.Color;
using MediaColorConverter = System.Windows.Media.ColorConverter;
using SolidBrush = System.Windows.Media.SolidColorBrush;
using WpfApplication = System.Windows.Application;

namespace NineMRoom.Client.App;

public sealed class SelectableTagItem : ObservableObject
{
    private bool _isSelected;

    public SelectableTagItem(string key, string label, bool isSelected = false)
    {
        Key = key;
        Label = label;
        _isSelected = isSelected;
    }

    public string Key { get; }
    public string Label { get; }

    public bool IsSelected
    {
        get => _isSelected;
        set => SetProperty(ref _isSelected, value);
    }
}

public sealed record OptionItem(string Key, string Label);

public sealed record CtdpChainDisplayItem(
    string Id,
    string Icon,
    MaterialDesignThemes.Wpf.PackIconKind IconKind,
    string Name,
    string UnitType,
    string RoleLabel,
    string SacredSeat,
    string HierarchyText,
    string StatsText,
    string GuardSummary,
    string BookingSummary,
    int NodeCount,
    int PrecedentCount,
    bool BookingEnabled,
    bool AllowProbeMode,
    bool IsActive,
    MediaBrush AccentBrush);

public sealed record CtdpPrecedentDisplayItem(
    string ChainId,
    string ChainName,
    string PrecedentId,
    string RuleText,
    string AppBadge,
    string CreatedText);

public sealed record RsipTreeDisplayItem(
    string Id,
    string Title,
    string Description,
    string TypeLabel,
    string AnchorText,
    bool HasAnchor,
    Thickness IndentMargin,
    MediaBrush ColorBrush,
    string DaysText,
    string InternalizationText,
    string SubtreeRiskText,
    bool HasSubtreeRisk,
    string RuleSummary,
    MediaBrush RuleBadgeBackground,
    MediaBrush RuleBadgeForeground,
    bool HasRule,
    string FaultBadge,
    bool HasFaultBadge);

public sealed record RsipAlertDisplayItem(
    string NodeId,
    string NodeTitle,
    string Date,
    string Reason);

public sealed record RsipGraphNodeItem(
    string Id,
    double X,
    double Y,
    double Width,
    double Height,
    string Title,
    string ShortDescription,
    MaterialDesignThemes.Wpf.PackIconKind TypeIconKind,
    string TypeBadge,
    MediaBrush AccentBrush,
    MediaBrush HeaderTintBrush,
    MediaBrush CardBorderBrush,
    Thickness CardBorderThickness,
    MediaBrush StatusDotBrush,
    string StatusShortText,
    string DaysBadge,
    string InternalizationLabel,
    double InternalizationPercent,
    string SubtreeBadge,
    bool HasSubtree,
    string FaultBadge,
    bool HasFault,
    bool IsSelected,
    MediaBrush CardBackgroundBrush,
    MediaBrush TitleBrush,
    MediaBrush MutedBrush,
    bool WillPrune);

public sealed record RsipGraphEdgeItem(
    Geometry LineGeometry,
    Geometry ArrowGeometry,
    MediaBrush StrokeBrush,
    double StrokeThickness,
    double StartDotX,
    double StartDotY);

public sealed class DisciplineViewModel : ObservableObject, IDisposable
{
    private readonly AppSettings _settings;
    private readonly Func<UsageSample?> _sampleProvider;
    private readonly Func<string> _serverBaseProvider;
    private readonly UsageDatabase _usageDatabase;
    private readonly CtdpEngine _ctdp;
    private readonly RsipEngine _rsip;

    public CtdpState GetCtdpSnapshot() => _ctdp.GetStateSnapshot();
    public RsipState GetRsipSnapshot() => _rsip.GetStateSnapshot();
    private readonly DisciplineAutomation _automation = new();
    private readonly Dispatcher _dispatcher;
    private readonly DispatcherTimer _secondTimer;
    private readonly DispatcherTimer _rsipEvalTimer;
    private readonly DispatcherTimer _autoSyncDebounce;
    private readonly DispatcherTimer _autoSyncPollTimer;
    private bool _applyingRemoteState;

    private Dictionary<string, RsipRuleEvaluation> _lastEvaluations = new(StringComparer.Ordinal);
    private string _selectedSection = "ctdp"; // ctdp | rsip | settings
    private bool _disposed;
    private bool _phaseFinishedNotified;
    private bool _isSyncing;
    private string _syncStatusText = "本机模式";
    private string _syncStatusToolTip = "在「统计」页绑定同步码后，任务链与国策树将自动跨端同步";

    // ==================== CTDP 活跃态 ====================
    private bool _hasActiveSession;
    private string _activeChainId = string.Empty;
    private string _activeTitle = string.Empty;
    private string _activePhaseBadge = string.Empty;
    private string _activeSacredSeat = string.Empty;
    private string _activeCountdownText = "00:00";
    private double _activeProgressPercent;
    private bool _isActiveBooking;
    private bool _isActiveProbe;
    private bool _isActiveFocus;

    // ==================== CTDP「下必为例」裁决 ====================
    private bool _hasPendingVerdict;
    private string _verdictChainId = string.Empty;
    private string _verdictChainName = string.Empty;
    private string _verdictTriggerDetail = string.Empty;
    private string _verdictRuleText = string.Empty;
    private string _verdictAllowedAppId = string.Empty;
    private string _selectedHeirChainId = string.Empty;

    // ==================== CTDP 链编辑器 ====================
    private bool _isChainEditorOpen;
    private string _editingChainId = string.Empty;
    private string _chainEditorTitle = "新建任务链";
    private string _editChainName = string.Empty;
    private string _editChainIcon = "⚔️";
    private string _editChainUnitType = "突击";
    private string _editChainRole = "elite";
    private string _editChainSacredSeat = string.Empty;
    private int _editChainDuration = 45;
    private bool _editChainAllowProbe = true;
    private int _editChainProbeMinutes = 5;
    private bool _editChainBookingEnabled = true;
    private string _editChainBookingSignal = "打一个响指";
    private int _editChainBookingDelay = 15;
    private string _editGuardMode = "blacklist";
    private string _editGuardKeywords = string.Empty;
    private int _editGuardGraceSeconds = 15;

    // ==================== RSIP 状态与编辑器 ====================
    private int _rsipActiveCount;
    private int _rsipMaxDepth;
    private int _rsipStableDays;
    private bool _rsipStrictDailyOne = true;
    private bool _rsipCanAddToday = true;
    private string _rsipDailyLimitHint = string.Empty;
    private bool _watertightActive;
    private string _watertightReason = string.Empty;

    private bool _isNodeEditorOpen;
    private string _editingNodeId = string.Empty;
    private string _nodeEditorTitle = "新增国策节点";
    private string _editNodeParentId = string.Empty;
    private string _editNodeTitle = string.Empty;
    private string _editNodeDesc = string.Empty;
    private string _editNodeType = "passive";
    private string _editNodeAnchor = string.Empty;
    private string _editNodeColor = "#4F8CFF";
    private int _editNodeFaultTolerance;
    private string _editRuleKind = "none";
    private bool _editRuleEnabled = true;
    private string _editRuleStartText = "23:30";
    private string _editRuleEndText = "07:00";
    private int _editRulePostUnlockMinutes = 30;
    private string _editRuleWakeStartText = "04:00";
    private int _editRuleDailyCapMinutes = 45;
    private string _editRuleKeywords = string.Empty;
    private int _editRuleGraceSeconds = 30;

    // ==================== RSIP 连坐剪枝确认 ====================
    private bool _hasPendingPrune;
    private string _pruneNodeId = string.Empty;
    private string _pruneSummaryText = string.Empty;
    private string _pruneReasonInput = "未能遵守该国策约定";

    // ==================== RSIP HoI4/Vic3 树图画布 ====================
    private string _rsipViewMode = "tree"; // tree | list
    private double _treeZoom = 1.0;
    private double _treeCanvasWidth = 720;
    private double _treeCanvasHeight = 360;
    private string _selectedRsipNodeId = string.Empty;
    private RsipTreeDisplayItem? _selectedRsipNode;

    // ==================== 状态块定制 ====================
    private bool _ctdpSyncToRoom = true;
    private string _ctdpTemplateFocus = StatusComposer.CtdpTemplate;
    private string _ctdpTemplateBooking = "⏳ 预约 {chain} {remaining}";
    private string _ctdpPreviewText = string.Empty;
    private bool _rsipSyncToRoom = true;
    private string _rsipTemplate = StatusComposer.RsipTemplate;
    private string _rsipPreviewText = string.Empty;

    public DisciplineViewModel(
        AppSettings settings,
        UsageDatabase usageDatabase,
        Func<UsageSample?> sampleProvider,
        Func<string> serverBaseProvider)
    {
        _settings = settings;
        _usageDatabase = usageDatabase;
        _sampleProvider = sampleProvider;
        _serverBaseProvider = serverBaseProvider;
        _dispatcher = WpfApplication.Current.Dispatcher;

        var dataDir = SettingsStore.GetDataDirectory();
        _ctdp = new CtdpEngine(Path.Combine(dataDir, "ctdp.json"));
        _rsip = new RsipEngine(Path.Combine(dataDir, "rsip.json"));

        _ctdp.StateChanged += () => _dispatcher.BeginInvoke(() =>
        {
            RefreshAll();
            ScheduleAutoSync();
        });
        _rsip.StateChanged += () => _dispatcher.BeginInvoke(() =>
        {
            RefreshAll();
            ScheduleAutoSync();
        });

        foreach (var (k, label) in DisciplinePresets.AppCategories)
        {
            GuardCategories.Add(new SelectableTagItem(k, label));
            RuleCategories.Add(new SelectableTagItem(k, label));
        }

        foreach (var unit in DisciplinePresets.UnitTypes)
        {
            UnitTypeOptions.Add(unit);
        }

        foreach (var (k, l) in DisciplinePresets.ChainRoles)
        {
            ChainRoleOptions.Add(new OptionItem(k, l));
        }

        GuardModeOptions.Add(new OptionItem("off", "关闭自动监考"));
        GuardModeOptions.Add(new OptionItem("blacklist", "黑名单拦截（切入指定分类/关键词触发判例）"));
        GuardModeOptions.Add(new OptionItem("whitelist", "白名单严格模式（仅允许指定分类/关键词）"));

        foreach (var (k, l) in DisciplinePresets.NodeTypes)
        {
            NodeTypeOptions.Add(new OptionItem(k, l));
        }

        foreach (var (k, l) in DisciplinePresets.RuleKinds)
        {
            RuleKindOptions.Add(new OptionItem(k, l));
        }

        foreach (var hex in DisciplinePresets.NodeColors)
        {
            ColorSwatches.Add(hex);
        }

        foreach (var p in DisciplinePresets.CtdpPresets())
        {
            CtdpPresetItems.Add(p);
        }

        foreach (var p in DisciplinePresets.RsipPresets())
        {
            RsipPresetItems.Add(p);
        }

        LoadSyncSettingsFromEngines();
        EvaluateRsipAutomation(notify: false);
        RefreshAll();

        _secondTimer = new DispatcherTimer { Interval = TimeSpan.FromSeconds(1) };
        _secondTimer.Tick += (_, _) => OnSecondTick();
        _secondTimer.Start();

        _rsipEvalTimer = new DispatcherTimer { Interval = TimeSpan.FromSeconds(15) };
        _rsipEvalTimer.Tick += (_, _) => EvaluateRsipAutomation(notify: true);
        _rsipEvalTimer.Start();

        _autoSyncDebounce = new DispatcherTimer { Interval = TimeSpan.FromSeconds(2) };
        _autoSyncDebounce.Tick += async (_, _) =>
        {
            _autoSyncDebounce.Stop();
            await SyncNowAsync(silent: true);
        };

        _autoSyncPollTimer = new DispatcherTimer { Interval = TimeSpan.FromSeconds(60) };
        _autoSyncPollTimer.Tick += async (_, _) => await SyncNowAsync(silent: true);
        _autoSyncPollTimer.Start();

        if (HasSyncKey)
        {
            _syncStatusText = "自动同步";
            _syncStatusToolTip = "已绑定同步码，改动后自动双向同步";
            _ = SyncNowAsync(silent: true);
        }
        else
        {
            _syncStatusText = "本机模式";
            _syncStatusToolTip = "在「统计」页绑定同步码后，任务链与国策树将自动跨端同步";
        }
    }

    public event Action<string, string>? SystemNotificationRequested;
    public event Action<string, string, ToastKind>? ToastRequested;
    public event Action? StatusChanged;

    public ObservableCollection<CtdpChainDisplayItem> Chains { get; } = new();
    public ObservableCollection<CtdpPrecedentDisplayItem> Precedents { get; } = new();
    public ObservableCollection<OptionItem> HeirChainOptions { get; } = new();
    public ObservableCollection<RsipTreeDisplayItem> TreeRows { get; } = new();
    public ObservableCollection<RsipGraphNodeItem> GraphNodes { get; } = new();
    public ObservableCollection<RsipGraphEdgeItem> GraphEdges { get; } = new();
    public ObservableCollection<RsipAlertDisplayItem> PendingAlerts { get; } = new();
    public ObservableCollection<OptionItem> ParentNodeOptions { get; } = new();
    public ObservableCollection<string> PruneAffectedTitles { get; } = new();

    public ObservableCollection<SelectableTagItem> GuardCategories { get; } = new();
    public ObservableCollection<SelectableTagItem> RuleCategories { get; } = new();
    public ObservableCollection<string> UnitTypeOptions { get; } = new();
    public ObservableCollection<OptionItem> ChainRoleOptions { get; } = new();
    public ObservableCollection<OptionItem> GuardModeOptions { get; } = new();
    public ObservableCollection<OptionItem> NodeTypeOptions { get; } = new();
    public ObservableCollection<OptionItem> RuleKindOptions { get; } = new();
    public ObservableCollection<string> ColorSwatches { get; } = new();
    public ObservableCollection<CtdpChainPreset> CtdpPresetItems { get; } = new();
    public ObservableCollection<RsipNodePreset> RsipPresetItems { get; } = new();

    private readonly HashSet<string> _pendingPruneIds = new(StringComparer.Ordinal);
    private bool _showFirstRunGuide;
    private int _guidePageIndex;
    private bool _guideDontShowAgain;

    public bool IsChainsEmpty => Chains.Count == 0;

    public bool ShowFirstRunGuide
    {
        get => _showFirstRunGuide;
        private set => SetProperty(ref _showFirstRunGuide, value);
    }

    public int GuidePageIndex
    {
        get => _guidePageIndex;
        private set
        {
            if (SetProperty(ref _guidePageIndex, value))
            {
                OnPropertyChanged(nameof(IsGuidePage1));
                OnPropertyChanged(nameof(IsGuidePage2));
            }
        }
    }

    public bool IsGuidePage1 => _guidePageIndex == 0;
    public bool IsGuidePage2 => _guidePageIndex == 1;

    public bool GuideDontShowAgain
    {
        get => _guideDontShowAgain;
        set => SetProperty(ref _guideDontShowAgain, value);
    }

    public void EnsureFirstRunGuideShown()
    {
        if (!_settings.DisciplineGuideDismissed && !_showFirstRunGuide)
        {
            GuidePageIndex = 0;
            ShowFirstRunGuide = true;
        }
    }

    public void NextGuidePage() => GuidePageIndex = 1;

    public void CloseFirstRunGuide()
    {
        ShowFirstRunGuide = false;
        if (_guideDontShowAgain)
        {
            _settings.DisciplineGuideDismissed = true;
            SettingsStore.Save(_settings, notify: false);
        }
    }

    private sealed record RsipPalette(
        string CanvasBg,
        string FrameBorder,
        string NodeBg,
        string NodeBgActive,
        string NodeBorder,
        string NodeBorderActive,
        string Accent,
        string Line,
        string LineMuted,
        string Text,
        string Muted,
        string PruneBg);

    private RsipPalette ActiveRsipPalette => (_settings.RsipTheme?.Trim().ToLowerInvariant()) switch
    {
        "tactical" => new RsipPalette("#0D1016", "#3C362B", "#151A23", "#211D15", "#5E533E", "#F3C766", "#F3C766", "#E5B85B", "#7B6943", "#F5F0E4", "#A39A88", "#2C1216"),
        "blueprint" => new RsipPalette("#071324", "#1E4266", "#0C1D35", "#112B4E", "#2C638F", "#38BDF8", "#38BDF8", "#38BDF8", "#2E6285", "#EAF6FF", "#8EB3CE", "#2C1216"),
        "emerald" => new RsipPalette("#081410", "#1C4A3A", "#0E201A", "#133026", "#296E55", "#34D399", "#34D399", "#34D399", "#2B6952", "#E6FAF2", "#8AB8A6", "#2C1216"),
        _ => new RsipPalette("#F4ECD8", "#B79C73", "#FCF8EE", "#FFF4E0", "#8E6F46", "#A43714", "#A43714", "#A43714", "#8D6F47", "#231A10", "#6D583F", "#FDE8E8"),
    };

    public MediaBrush RsipCanvasBgBrush => BrushFromHex(ActiveRsipPalette.CanvasBg);
    public MediaBrush RsipCanvasBorderBrush => BrushFromHex(ActiveRsipPalette.FrameBorder);

    public void RefreshRsipTheme()
    {
        OnPropertyChanged(nameof(RsipCanvasBgBrush));
        OnPropertyChanged(nameof(RsipCanvasBorderBrush));
        RefreshAll();
    }

    public void CreateChainFromWizard(string ritual, int durationMinutes)
    {
        var cleanRitual = string.IsNullOrWhiteSpace(ritual) ? "戴上降噪耳机" : ritual.Trim();
        var cleanDuration = Math.Clamp(durationMinutes, 5, 180);
        var chain = new CtdpChain
        {
            Id = Guid.NewGuid().ToString("N")[..10],
            Name = "核心专注主链",
            Icon = "⚔️",
            UnitType = "专注",
            Role = "elite",
            SacredSeat = cleanRitual,
            DurationMinutes = cleanDuration,
            AllowProbeMode = true,
            ProbeMinutes = 5,
            BookingEnabled = true,
            BookingSignal = "设定 15 分钟预约",
            BookingDelayMinutes = 15,
            FocusGuard = new CtdpFocusGuard
            {
                Mode = "blacklist",
                Categories = ["game", "media", "social"],
                GraceSeconds = 15
            }
        };
        _ctdp.SaveChain(chain);
        ToastRequested?.Invoke("任务链已建立", $"已创建「{chain.Name}」({cleanDuration} 分钟)", ToastKind.Success);
        StatusChanged?.Invoke();
    }

    public bool HasSyncKey => !string.IsNullOrWhiteSpace(_settings.SyncKey);
    public bool IsSyncing { get => _isSyncing; private set => SetProperty(ref _isSyncing, value); }
    public string SyncStatusText { get => _syncStatusText; private set => SetProperty(ref _syncStatusText, value); }
    public string SyncStatusToolTip { get => _syncStatusToolTip; private set => SetProperty(ref _syncStatusToolTip, value); }

    public string SelectedSection
    {
        get => _selectedSection;
        set
        {
            if (SetProperty(ref _selectedSection, value))
            {
                OnPropertyChanged(nameof(IsCtdpSection));
                OnPropertyChanged(nameof(IsRsipSection));
                OnPropertyChanged(nameof(IsSettingsSection));
            }
        }
    }

    public bool IsCtdpSection => _selectedSection == "ctdp";
    public bool IsRsipSection => _selectedSection == "rsip";
    public bool IsSettingsSection => _selectedSection == "settings";

    // ==================== CTDP 属性 ====================
    public bool HasActiveSession { get => _hasActiveSession; private set => SetProperty(ref _hasActiveSession, value); }
    public string ActiveTitle { get => _activeTitle; private set => SetProperty(ref _activeTitle, value); }
    public string ActivePhaseBadge { get => _activePhaseBadge; private set => SetProperty(ref _activePhaseBadge, value); }
    public string ActiveSacredSeat { get => _activeSacredSeat; private set => SetProperty(ref _activeSacredSeat, value); }
    public string ActiveCountdownText { get => _activeCountdownText; private set => SetProperty(ref _activeCountdownText, value); }
    public double ActiveProgressPercent { get => _activeProgressPercent; private set => SetProperty(ref _activeProgressPercent, value); }
    public bool IsActiveBooking { get => _isActiveBooking; private set => SetProperty(ref _isActiveBooking, value); }
    public bool IsActiveProbe { get => _isActiveProbe; private set => SetProperty(ref _isActiveProbe, value); }
    public bool IsActiveFocus { get => _isActiveFocus; private set => SetProperty(ref _isActiveFocus, value); }

    public bool HasPendingVerdict { get => _hasPendingVerdict; private set => SetProperty(ref _hasPendingVerdict, value); }
    public string VerdictChainName { get => _verdictChainName; private set => SetProperty(ref _verdictChainName, value); }
    public string VerdictTriggerDetail { get => _verdictTriggerDetail; private set => SetProperty(ref _verdictTriggerDetail, value); }
    public string VerdictRuleText { get => _verdictRuleText; set => SetProperty(ref _verdictRuleText, value); }
    public string VerdictAllowedAppId { get => _verdictAllowedAppId; set => SetProperty(ref _verdictAllowedAppId, value); }
    public string SelectedHeirChainId { get => _selectedHeirChainId; set => SetProperty(ref _selectedHeirChainId, value); }
    public bool HasPrecedents => Precedents.Count > 0;

    public bool IsChainEditorOpen { get => _isChainEditorOpen; set => SetProperty(ref _isChainEditorOpen, value); }
    public string ChainEditorTitle { get => _chainEditorTitle; private set => SetProperty(ref _chainEditorTitle, value); }
    public string EditChainName { get => _editChainName; set => SetProperty(ref _editChainName, value); }
    public string EditChainIcon { get => _editChainIcon; set => SetProperty(ref _editChainIcon, value); }
    public string EditChainUnitType { get => _editChainUnitType; set => SetProperty(ref _editChainUnitType, value); }
    public string EditChainRole { get => _editChainRole; set => SetProperty(ref _editChainRole, value); }
    public string EditChainSacredSeat { get => _editChainSacredSeat; set => SetProperty(ref _editChainSacredSeat, value); }
    public int EditChainDuration { get => _editChainDuration; set => SetProperty(ref _editChainDuration, value); }
    public bool EditChainAllowProbe { get => _editChainAllowProbe; set => SetProperty(ref _editChainAllowProbe, value); }
    public int EditChainProbeMinutes { get => _editChainProbeMinutes; set => SetProperty(ref _editChainProbeMinutes, value); }
    public bool EditChainBookingEnabled { get => _editChainBookingEnabled; set => SetProperty(ref _editChainBookingEnabled, value); }
    public string EditChainBookingSignal { get => _editChainBookingSignal; set => SetProperty(ref _editChainBookingSignal, value); }
    public int EditChainBookingDelay { get => _editChainBookingDelay; set => SetProperty(ref _editChainBookingDelay, value); }
    public string EditGuardMode { get => _editGuardMode; set => SetProperty(ref _editGuardMode, value); }
    public string EditGuardKeywords { get => _editGuardKeywords; set => SetProperty(ref _editGuardKeywords, value); }
    public int EditGuardGraceSeconds { get => _editGuardGraceSeconds; set => SetProperty(ref _editGuardGraceSeconds, value); }

    // ==================== RSIP 属性 ====================
    public int RsipActiveCount { get => _rsipActiveCount; private set => SetProperty(ref _rsipActiveCount, value); }
    public int RsipMaxDepth { get => _rsipMaxDepth; private set => SetProperty(ref _rsipMaxDepth, value); }
    public int RsipStableDays { get => _rsipStableDays; private set => SetProperty(ref _rsipStableDays, value); }
    public bool RsipCanAddToday { get => _rsipCanAddToday; private set => SetProperty(ref _rsipCanAddToday, value); }
    public string RsipDailyLimitHint { get => _rsipDailyLimitHint; private set => SetProperty(ref _rsipDailyLimitHint, value); }
    public bool HasPendingAlerts => PendingAlerts.Count > 0;
    public bool HasTreeRows => TreeRows.Count > 0;
    public bool IsTreeEmpty => TreeRows.Count == 0;

    public bool RsipStrictDailyOne
    {
        get => _rsipStrictDailyOne;
        set
        {
            if (SetProperty(ref _rsipStrictDailyOne, value))
            {
                _rsip.UpdatePreferences(_rsipSyncToRoom, _rsipTemplate, value);
            }
        }
    }

    public bool WatertightActive
    {
        get => _watertightActive;
        set
        {
            if (SetProperty(ref _watertightActive, value))
            {
                _rsip.SetWatertight(value, _watertightReason);
                ToastRequested?.Invoke("水密隔舱", value ? "已开启不可抗力保护，暂缓剪枝结算。" : "已关闭水密隔舱，恢复正常国策运转。", ToastKind.Info);
            }
        }
    }

    public string WatertightReason
    {
        get => _watertightReason;
        set
        {
            if (SetProperty(ref _watertightReason, value) && _watertightActive)
            {
                _rsip.SetWatertight(true, value);
            }
        }
    }

    public bool IsNodeEditorOpen { get => _isNodeEditorOpen; set => SetProperty(ref _isNodeEditorOpen, value); }
    public string NodeEditorTitle { get => _nodeEditorTitle; private set => SetProperty(ref _nodeEditorTitle, value); }
    public string EditNodeParentId { get => _editNodeParentId; set => SetProperty(ref _editNodeParentId, value); }
    public string EditNodeTitle { get => _editNodeTitle; set => SetProperty(ref _editNodeTitle, value); }
    public string EditNodeDesc { get => _editNodeDesc; set => SetProperty(ref _editNodeDesc, value); }
    public string EditNodeType { get => _editNodeType; set => SetProperty(ref _editNodeType, value); }
    public string EditNodeAnchor { get => _editNodeAnchor; set => SetProperty(ref _editNodeAnchor, value); }
    public string EditNodeColor { get => _editNodeColor; set => SetProperty(ref _editNodeColor, value); }
    public int EditNodeFaultTolerance { get => _editNodeFaultTolerance; set => SetProperty(ref _editNodeFaultTolerance, value); }

    public string EditRuleKind
    {
        get => _editRuleKind;
        set
        {
            if (SetProperty(ref _editRuleKind, value))
            {
                OnPropertyChanged(nameof(IsEditRuleTimeWindow));
                OnPropertyChanged(nameof(IsEditRulePostUnlock));
                OnPropertyChanged(nameof(IsEditRuleDailyCap));
                OnPropertyChanged(nameof(HasEditRule));
            }
        }
    }

    public bool HasEditRule => _editRuleKind != "none";
    public bool IsEditRuleTimeWindow => _editRuleKind == "time_window_ban";
    public bool IsEditRulePostUnlock => _editRuleKind == "post_unlock_ban";
    public bool IsEditRuleDailyCap => _editRuleKind == "daily_category_cap";

    public bool EditRuleEnabled { get => _editRuleEnabled; set => SetProperty(ref _editRuleEnabled, value); }
    public string EditRuleStartText { get => _editRuleStartText; set => SetProperty(ref _editRuleStartText, value); }
    public string EditRuleEndText { get => _editRuleEndText; set => SetProperty(ref _editRuleEndText, value); }
    public int EditRulePostUnlockMinutes { get => _editRulePostUnlockMinutes; set => SetProperty(ref _editRulePostUnlockMinutes, value); }
    public string EditRuleWakeStartText { get => _editRuleWakeStartText; set => SetProperty(ref _editRuleWakeStartText, value); }
    public int EditRuleDailyCapMinutes { get => _editRuleDailyCapMinutes; set => SetProperty(ref _editRuleDailyCapMinutes, value); }
    public string EditRuleKeywords { get => _editRuleKeywords; set => SetProperty(ref _editRuleKeywords, value); }
    public int EditRuleGraceSeconds { get => _editRuleGraceSeconds; set => SetProperty(ref _editRuleGraceSeconds, value); }

    public bool HasPendingPrune { get => _hasPendingPrune; private set => SetProperty(ref _hasPendingPrune, value); }
    public string PruneSummaryText { get => _pruneSummaryText; private set => SetProperty(ref _pruneSummaryText, value); }
    public string PruneReasonInput { get => _pruneReasonInput; set => SetProperty(ref _pruneReasonInput, value); }

    public string RsipViewMode
    {
        get => _rsipViewMode;
        set
        {
            if (SetProperty(ref _rsipViewMode, value))
            {
                OnPropertyChanged(nameof(IsRsipTreeMode));
                OnPropertyChanged(nameof(IsRsipListMode));
            }
        }
    }

    public bool IsRsipTreeMode => _rsipViewMode == "tree";
    public bool IsRsipListMode => _rsipViewMode == "list";

    public double TreeZoom
    {
        get => _treeZoom;
        set
        {
            var clamped = Math.Clamp(Math.Round(value, 2), 0.55, 1.45);
            if (SetProperty(ref _treeZoom, clamped))
            {
                OnPropertyChanged(nameof(TreeZoomText));
            }
        }
    }

    public string TreeZoomText => $"{(int)Math.Round(_treeZoom * 100)}%";
    public double TreeCanvasWidth { get => _treeCanvasWidth; private set => SetProperty(ref _treeCanvasWidth, value); }
    public double TreeCanvasHeight { get => _treeCanvasHeight; private set => SetProperty(ref _treeCanvasHeight, value); }
    public RsipTreeDisplayItem? SelectedRsipNode { get => _selectedRsipNode; private set { if (SetProperty(ref _selectedRsipNode, value)) OnPropertyChanged(nameof(HasSelectedRsipNode)); } }
    public bool HasSelectedRsipNode => _selectedRsipNode is not null;

    public void ZoomInTree() => TreeZoom += 0.15;
    public void ZoomOutTree() => TreeZoom -= 0.15;
    public void ResetTreeZoom() => TreeZoom = 1.0;

    public void SelectRsipNode(string? nodeId)
    {
        _selectedRsipNodeId = nodeId ?? string.Empty;
        RefreshRsipView();
    }

    // ==================== 状态块定制属性 ====================
    public bool CtdpSyncToRoom
    {
        get => _ctdpSyncToRoom;
        set
        {
            if (SetProperty(ref _ctdpSyncToRoom, value))
            {
                SaveTemplatePreferences();
            }
        }
    }

    public string CtdpTemplateFocus
    {
        get => _ctdpTemplateFocus;
        set
        {
            if (SetProperty(ref _ctdpTemplateFocus, value))
            {
                UpdateTemplatePreviews();
            }
        }
    }

    public string CtdpTemplateBooking
    {
        get => _ctdpTemplateBooking;
        set
        {
            if (SetProperty(ref _ctdpTemplateBooking, value))
            {
                UpdateTemplatePreviews();
            }
        }
    }

    public string CtdpPreviewText { get => _ctdpPreviewText; private set => SetProperty(ref _ctdpPreviewText, value); }

    public bool RsipSyncToRoom
    {
        get => _rsipSyncToRoom;
        set
        {
            if (SetProperty(ref _rsipSyncToRoom, value))
            {
                SaveTemplatePreferences();
            }
        }
    }

    public string RsipTemplate
    {
        get => _rsipTemplate;
        set
        {
            if (SetProperty(ref _rsipTemplate, value))
            {
                UpdateTemplatePreviews();
            }
        }
    }

    public string RsipPreviewText { get => _rsipPreviewText; private set => SetProperty(ref _rsipPreviewText, value); }

    // ==================== 供 MainViewModel 调用的房间状态块接口 ====================
    public CtdpStatusSnapshot? GetCtdpStatusSnapshot() => _ctdp.BuildStatusSnapshot();
    public RsipStatusSnapshot? GetRsipStatusSnapshot() => _rsip.BuildStatusSnapshot();

    // ==================== CTDP 操作 ====================
    public void StartBooking(string chainId)
    {
        _phaseFinishedNotified = false;
        _automation.ResetFocusGuardStreak();
        if (_ctdp.StartBooking(chainId, out var msg))
        {
            ToastRequested?.Invoke("CTDP 预约", msg, ToastKind.Success);
            StatusChanged?.Invoke();
        }
        else
        {
            ToastRequested?.Invoke("无法预约", msg, ToastKind.Warning);
        }
    }

    public void StartFocus(string chainId, bool isProbe)
    {
        _phaseFinishedNotified = false;
        _automation.ResetFocusGuardStreak();
        if (_ctdp.StartFocus(chainId, isProbe, out var msg))
        {
            ToastRequested?.Invoke(isProbe ? "侦查启动" : "任务链启动", msg, ToastKind.Success);
            StatusChanged?.Invoke();
        }
        else
        {
            ToastRequested?.Invoke("启动失败", msg, ToastKind.Warning);
        }
    }

    public void CompleteActiveUnit()
    {
        _phaseFinishedNotified = false;
        _automation.ResetFocusGuardStreak();
        if (_ctdp.CompleteActiveUnit(out var msg))
        {
            ToastRequested?.Invoke("CTDP 推进", msg, ToastKind.Success);
            StatusChanged?.Invoke();
        }
        else
        {
            ToastRequested?.Invoke("提示", msg, ToastKind.Info);
        }
    }

    public void PromoteProbe()
    {
        _phaseFinishedNotified = false;
        if (_ctdp.PromoteProbeToFocus(out var msg))
        {
            ToastRequested?.Invoke("侦查转正", msg, ToastKind.Success);
            StatusChanged?.Invoke();
        }
    }

    public void ExitProbeGuiltFree()
    {
        _phaseFinishedNotified = false;
        if (_ctdp.ExitProbeGuiltFree(out var msg))
        {
            ToastRequested?.Invoke("无罪退出", msg, ToastKind.Info);
            StatusChanged?.Invoke();
        }
    }

    public void CancelActiveSession()
    {
        _phaseFinishedNotified = false;
        _automation.ResetFocusGuardStreak();
        if (_ctdp.CancelBookingOrSession(out var msg))
        {
            ToastRequested?.Invoke("已结束", msg, ToastKind.Info);
            StatusChanged?.Invoke();
        }
    }

    public void OpenManualVerdict(string? chainId = null)
    {
        var state = _ctdp.GetStateSnapshot();
        var id = !string.IsNullOrWhiteSpace(chainId) ? chainId : state.ActiveSession?.ChainId;
        var chain = state.Chains.FirstOrDefault(c => c.Id == id) ?? state.Chains.FirstOrDefault();
        if (chain is null)
        {
            return;
        }

        OpenVerdictPanel(chain.Id, chain.Name, "手动发起「下必为例」裁决：决定允许此例外永久写入法典，或判定本链断裂。", string.Empty, string.Empty);
    }

    public void CommitVerdictAllowPrecedent()
    {
        if (!_hasPendingVerdict)
        {
            return;
        }

        if (_ctdp.VerdictAllowPrecedent(_verdictChainId, _verdictRuleText, _verdictAllowedAppId, out var msg))
        {
            HasPendingVerdict = false;
            _automation.ResetFocusGuardStreak();
            ToastRequested?.Invoke("下必为例 / 写入判例", msg, ToastKind.Success);
        }
    }

    public void CommitVerdictBreakChain()
    {
        if (!_hasPendingVerdict)
        {
            return;
        }

        var heirId = string.IsNullOrWhiteSpace(_selectedHeirChainId) ? null : _selectedHeirChainId;
        if (_ctdp.VerdictBreakChain(_verdictChainId, heirId, _verdictTriggerDetail, out var msg))
        {
            HasPendingVerdict = false;
            _automation.ResetFocusGuardStreak();
            ToastRequested?.Invoke("判链裁决", msg, ToastKind.Warning);
            StatusChanged?.Invoke();
        }
    }

    public void DismissVerdict() => HasPendingVerdict = false;

    public void RemovePrecedent(string chainId, string precedentId)
    {
        if (_ctdp.RemovePrecedent(chainId, precedentId))
        {
            ToastRequested?.Invoke("已移除判例", "该条判例已从法典中删除。", ToastKind.Info);
        }
    }

    public void BeginCreateChain(CtdpChainPreset? preset = null)
    {
        _editingChainId = string.Empty;
        ChainEditorTitle = preset is null ? "新建自定义任务链" : $"基于预设新建：{preset.Label}";
        EditChainName = preset?.Name ?? string.Empty;
        EditChainIcon = preset?.Icon ?? "⚔️";
        EditChainUnitType = preset?.UnitType ?? "突击";
        EditChainRole = preset?.Role ?? "normal";
        EditChainSacredSeat = preset?.SacredSeat ?? "坐上书桌椅，深呼吸 3 次";
        EditChainDuration = preset?.DurationMinutes ?? 45;
        EditChainAllowProbe = true;
        EditChainProbeMinutes = preset?.ProbeMinutes ?? 5;
        EditChainBookingEnabled = true;
        EditChainBookingSignal = preset?.BookingSignal ?? "打一个响指";
        EditChainBookingDelay = preset?.BookingDelayMinutes ?? 15;
        EditGuardMode = preset?.FocusGuard.Mode ?? "blacklist";
        EditGuardKeywords = preset is null ? string.Empty : string.Join(", ", preset.FocusGuard.AppKeywords);
        EditGuardGraceSeconds = preset?.FocusGuard.GraceSeconds ?? 15;

        var cats = preset?.FocusGuard.Categories ?? new List<string> { "game", "media", "social" };
        foreach (var item in GuardCategories)
        {
            item.IsSelected = cats.Contains(item.Key, StringComparer.OrdinalIgnoreCase);
        }

        IsChainEditorOpen = true;
    }

    public void BeginEditChain(string chainId)
    {
        var chain = _ctdp.GetStateSnapshot().Chains.FirstOrDefault(c => c.Id == chainId);
        if (chain is null)
        {
            return;
        }

        _editingChainId = chain.Id;
        ChainEditorTitle = $"编辑任务链：{chain.Name}";
        EditChainName = chain.Name;
        EditChainIcon = chain.Icon;
        EditChainUnitType = chain.UnitType;
        EditChainRole = chain.Role;
        EditChainSacredSeat = chain.SacredSeat;
        EditChainDuration = chain.DurationMinutes;
        EditChainAllowProbe = chain.AllowProbeMode;
        EditChainProbeMinutes = chain.ProbeMinutes;
        EditChainBookingEnabled = chain.BookingEnabled;
        EditChainBookingSignal = chain.BookingSignal;
        EditChainBookingDelay = chain.BookingDelayMinutes;
        EditGuardMode = chain.FocusGuard.Mode;
        EditGuardKeywords = string.Join(", ", chain.FocusGuard.AppKeywords);
        EditGuardGraceSeconds = chain.FocusGuard.GraceSeconds;

        foreach (var item in GuardCategories)
        {
            item.IsSelected = chain.FocusGuard.Categories.Contains(item.Key, StringComparer.OrdinalIgnoreCase);
        }

        IsChainEditorOpen = true;
    }

    public void SaveEditingChain()
    {
        if (string.IsNullOrWhiteSpace(_editChainName))
        {
            ToastRequested?.Invoke("请填写名称", "任务链名称不能为空。", ToastKind.Warning);
            return;
        }

        var chain = new CtdpChain
        {
            Id = string.IsNullOrWhiteSpace(_editingChainId) ? Guid.NewGuid().ToString("N")[..10] : _editingChainId,
            Name = _editChainName.Trim(),
            Icon = string.IsNullOrWhiteSpace(_editChainIcon) ? "⛓️" : _editChainIcon.Trim(),
            UnitType = string.IsNullOrWhiteSpace(_editChainUnitType) ? "突击" : _editChainUnitType.Trim(),
            Role = _editChainRole,
            SacredSeat = _editChainSacredSeat?.Trim() ?? string.Empty,
            DurationMinutes = Math.Clamp(_editChainDuration, 1, 360),
            AllowProbeMode = _editChainAllowProbe,
            ProbeMinutes = Math.Clamp(_editChainProbeMinutes, 1, 30),
            BookingEnabled = _editChainBookingEnabled,
            BookingSignal = _editChainBookingSignal?.Trim() ?? "打一个响指",
            BookingDelayMinutes = Math.Clamp(_editChainBookingDelay, 1, 60),
            FocusGuard = new CtdpFocusGuard
            {
                Mode = _editGuardMode,
                Categories = GuardCategories.Where(c => c.IsSelected).Select(c => c.Key).ToList(),
                AppKeywords = SplitKeywords(_editGuardKeywords),
                GraceSeconds = Math.Clamp(_editGuardGraceSeconds, 3, 300)
            }
        };

        _ctdp.SaveChain(chain);
        IsChainEditorOpen = false;
        ToastRequested?.Invoke("已保存任务链", $"「{chain.Name}」配置已生效。", ToastKind.Success);
    }

    public void DeleteChain(string chainId)
    {
        if (_ctdp.DeleteChain(chainId))
        {
            ToastRequested?.Invoke("已删除", "任务链已移除。", ToastKind.Info);
            StatusChanged?.Invoke();
        }
    }

    // ==================== RSIP 操作 ====================
    public void BeginCreateNode(string? parentId = null, RsipNodePreset? preset = null)
    {
        _editingNodeId = string.Empty;
        NodeEditorTitle = preset is null
            ? (string.IsNullOrWhiteSpace(parentId) ? "新增根国策" : "新增子国策")
            : $"基于预设新增：{preset.Title}";
        EditNodeParentId = parentId ?? string.Empty;
        EditNodeTitle = preset?.Title ?? string.Empty;
        EditNodeDesc = preset?.Description ?? string.Empty;
        EditNodeType = preset?.NodeType ?? "passive";
        EditNodeAnchor = preset?.AnchorTrigger ?? string.Empty;
        EditNodeColor = preset?.ColorHex ?? "#4F8CFF";
        EditNodeFaultTolerance = preset?.FaultTolerance ?? 0;

        var rule = preset?.Rule ?? new RsipAutomationRule();
        EditRuleKind = rule.Kind;
        EditRuleEnabled = rule.Kind != "none" && rule.Enabled;
        EditRuleStartText = DisciplinePresets.FormatMinuteOfDay(rule.StartMinute);
        EditRuleEndText = DisciplinePresets.FormatMinuteOfDay(rule.EndMinute);
        EditRulePostUnlockMinutes = rule.PostUnlockMinutes;
        EditRuleWakeStartText = DisciplinePresets.FormatMinuteOfDay(rule.WakeWindowStartMinute);
        EditRuleDailyCapMinutes = rule.DailyCapMinutes;
        EditRuleKeywords = string.Join(", ", rule.AppKeywords);
        EditRuleGraceSeconds = rule.GraceSeconds;

        foreach (var item in RuleCategories)
        {
            item.IsSelected = rule.Categories.Contains(item.Key, StringComparer.OrdinalIgnoreCase);
        }

        IsNodeEditorOpen = true;
    }

    public void BeginEditNode(string nodeId)
    {
        var node = _rsip.GetStateSnapshot().Nodes.FirstOrDefault(n => n.Id == nodeId);
        if (node is null)
        {
            return;
        }

        _editingNodeId = node.Id;
        NodeEditorTitle = $"编辑国策：{node.Title}";
        EditNodeParentId = node.ParentId ?? string.Empty;
        EditNodeTitle = node.Title;
        EditNodeDesc = node.Description;
        EditNodeType = node.NodeType;
        EditNodeAnchor = node.AnchorTrigger;
        EditNodeColor = node.ColorHex;
        EditNodeFaultTolerance = node.FaultTolerance;

        EditRuleKind = node.Rule.Kind;
        EditRuleEnabled = node.Rule.Enabled;
        EditRuleStartText = DisciplinePresets.FormatMinuteOfDay(node.Rule.StartMinute);
        EditRuleEndText = DisciplinePresets.FormatMinuteOfDay(node.Rule.EndMinute);
        EditRulePostUnlockMinutes = node.Rule.PostUnlockMinutes;
        EditRuleWakeStartText = DisciplinePresets.FormatMinuteOfDay(node.Rule.WakeWindowStartMinute);
        EditRuleDailyCapMinutes = node.Rule.DailyCapMinutes;
        EditRuleKeywords = string.Join(", ", node.Rule.AppKeywords);
        EditRuleGraceSeconds = node.Rule.GraceSeconds;

        foreach (var item in RuleCategories)
        {
            item.IsSelected = node.Rule.Categories.Contains(item.Key, StringComparer.OrdinalIgnoreCase);
        }

        IsNodeEditorOpen = true;
    }

    public void SaveEditingNode()
    {
        if (string.IsNullOrWhiteSpace(_editNodeTitle))
        {
            ToastRequested?.Invoke("请填写标题", "国策名称不能为空。", ToastKind.Warning);
            return;
        }

        var startMin = 23 * 60 + 30;
        var endMin = 7 * 60;
        if (_editRuleKind == "time_window_ban")
        {
            if (!DisciplinePresets.TryParseMinuteOfDay(_editRuleStartText, out startMin) ||
                !DisciplinePresets.TryParseMinuteOfDay(_editRuleEndText, out endMin))
            {
                ToastRequested?.Invoke("时间格式无效", "请使用 HH:mm 格式（例如 23:30 与 07:00）。", ToastKind.Warning);
                return;
            }
        }

        var wakeStartMin = 4 * 60;
        if (_editRuleKind == "post_unlock_ban" &&
            !DisciplinePresets.TryParseMinuteOfDay(_editRuleWakeStartText, out wakeStartMin))
        {
            ToastRequested?.Invoke("时间格式无效", "清晨起算点请使用 HH:mm 格式（例如 04:00）。", ToastKind.Warning);
            return;
        }

        var node = new RsipNode
        {
            Id = string.IsNullOrWhiteSpace(_editingNodeId) ? Guid.NewGuid().ToString("N")[..10] : _editingNodeId,
            ParentId = string.IsNullOrWhiteSpace(_editNodeParentId) ? null : _editNodeParentId,
            Title = _editNodeTitle.Trim(),
            Description = _editNodeDesc?.Trim() ?? string.Empty,
            NodeType = _editNodeType,
            AnchorTrigger = _editNodeAnchor?.Trim() ?? string.Empty,
            ColorHex = string.IsNullOrWhiteSpace(_editNodeColor) ? "#4F8CFF" : _editNodeColor.Trim(),
            FaultTolerance = Math.Clamp(_editNodeFaultTolerance, 0, 10),
            Rule = new RsipAutomationRule
            {
                Kind = _editRuleKind,
                Enabled = _editRuleKind != "none" && _editRuleEnabled,
                StartMinute = startMin,
                EndMinute = endMin,
                PostUnlockMinutes = Math.Clamp(_editRulePostUnlockMinutes, 1, 240),
                WakeWindowStartMinute = Math.Clamp(wakeStartMin, 0, 12 * 60),
                MinSleepGapMinutes = 180,
                DailyCapMinutes = Math.Clamp(_editRuleDailyCapMinutes, 1, 720),
                Categories = RuleCategories.Where(c => c.IsSelected).Select(c => c.Key).ToList(),
                AppKeywords = SplitKeywords(_editRuleKeywords),
                GraceSeconds = Math.Clamp(_editRuleGraceSeconds, 0, 600)
            }
        };

        var ok = string.IsNullOrWhiteSpace(_editingNodeId)
            ? _rsip.AddNode(node, out var msg)
            : _rsip.UpdateNode(node, out msg);

        if (ok)
        {
            IsNodeEditorOpen = false;
            EvaluateRsipAutomation(notify: false);
            ToastRequested?.Invoke("RSIP 国策树", msg, ToastKind.Success);
            StatusChanged?.Invoke();
        }
        else
        {
            ToastRequested?.Invoke("未能添加国策", msg, ToastKind.Warning);
        }
    }

    public void RequestPrunePreview(string nodeId, string? defaultReason = null)
    {
        var affected = _rsip.PreviewCascadeDelete(nodeId);
        if (affected.Count == 0)
        {
            return;
        }

        _pruneNodeId = nodeId;
        _pendingPruneIds.Clear();
        PruneAffectedTitles.Clear();
        foreach (var item in affected)
        {
            _pendingPruneIds.Add(item.Id);
            PruneAffectedTitles.Add($"• {item.Title}（已坚持 {item.ConsecutiveDays} 天）");
        }

        PruneReasonInput = string.IsNullOrWhiteSpace(defaultReason) ? "未能遵守该国策约定" : defaultReason;
        PruneSummaryText = affected.Count > 1
            ? $"栈式连坐剪枝将移除「{affected[0].Title}」及其下属 {affected.Count - 1} 个子节点（共 {affected.Count} 项），历史内化天数永久保留："
            : $"将移除国策「{affected[0].Title}」，其历史内化天数将永久保留：";
        HasPendingPrune = true;
        RefreshAll();
    }

    public void ConfirmPrune()
    {
        if (!_hasPendingPrune)
        {
            return;
        }

        if (_rsip.ReportViolation(_pruneNodeId, _pruneReasonInput, out var msg))
        {
            _pendingPruneIds.Clear();
            HasPendingPrune = false;
            EvaluateRsipAutomation(notify: false);
            ToastRequested?.Invoke("国策树结算", msg, ToastKind.Warning);
            StatusChanged?.Invoke();
        }
    }

    public void CancelPrune()
    {
        _pendingPruneIds.Clear();
        HasPendingPrune = false;
        RefreshAll();
    }

    public void SettleToday()
    {
        if (_rsip.SettleToday(out var msg))
        {
            ToastRequested?.Invoke("每日国策结算", msg, ToastKind.Success);
            StatusChanged?.Invoke();
        }
        else
        {
            ToastRequested?.Invoke("提示", msg, ToastKind.Info);
        }
    }

    public void DismissAlert(string nodeId, string date) => _rsip.DismissAlert(nodeId, date);

    public void SaveTemplatePreferences()
    {
        _ctdp.UpdateSyncSettings(_ctdpSyncToRoom, _ctdpTemplateFocus, _ctdpTemplateBooking);
        _rsip.UpdatePreferences(_rsipSyncToRoom, _rsipTemplate, _rsipStrictDailyOne);
        UpdateTemplatePreviews();
        StatusChanged?.Invoke();
        ToastRequested?.Invoke("已保存状态块配置", "房间状态模板已立即生效。", ToastKind.Success);
    }

    // ==================== 跨端 Sync Key 双向同步 ====================
    public async Task SyncNowAsync(bool silent = false)
    {
        if (!HasSyncKey || IsSyncing)
        {
            return;
        }

        var syncCtdp = _settings.SyncCtdpEnabled;
        var syncRsip = _settings.SyncRsipEnabled;
        if (!syncCtdp && !syncRsip)
        {
            if (!silent)
            {
                ToastRequested?.Invoke("未开启同步", "已在「统计」页关闭任务链与国策树同步。", ToastKind.Info);
            }
            return;
        }

        IsSyncing = true;
        try
        {
            var server = _serverBaseProvider();
            var key = _settings.SyncKey;
            var deviceId = _settings.ClientId;

            if (syncCtdp)
            {
                await SyncNamespaceAsync(
                    server, key, deviceId, "ctdp",
                    () => _ctdp.GetStateSnapshot(),
                    s => (s.SyncRevision, s.UpdatedAt),
                    (s, rev) =>
                    {
                        _applyingRemoteState = true;
                        try { _ctdp.ReplaceState(s, rev); }
                        finally { _applyingRemoteState = false; }
                    });
            }

            if (syncRsip)
            {
                await SyncNamespaceAsync(
                    server, key, deviceId, "rsip",
                    () => _rsip.GetStateSnapshot(),
                    s => (s.SyncRevision, s.UpdatedAt),
                    (s, rev) =>
                    {
                        _applyingRemoteState = true;
                        try { _rsip.ReplaceState(s, rev); }
                        finally { _applyingRemoteState = false; }
                    });
            }

            SyncStatusText = $"已同步  {DateTime.Now:HH:mm}";
            SyncStatusToolTip = $"上次自动双向同步时间：{DateTime.Now:HH:mm:ss}";
            if (!silent)
            {
                var summary = (syncCtdp, syncRsip) switch
                {
                    (true, true) => "CTDP 任务链与 RSIP 国策树已与云端同步。",
                    (true, false) => "CTDP 任务链已与云端同步。",
                    _ => "RSIP 国策树已与云端同步。"
                };
                ToastRequested?.Invoke("同步完成", summary, ToastKind.Success);
            }
        }
        catch (Exception ex)
        {
            SyncStatusText = "同步异常";
            SyncStatusToolTip = $"同步失败：{ex.Message}（可在「统计」页检查独立同步服务器地址）";
            if (!silent)
            {
                ToastRequested?.Invoke("同步失败", ex.Message, ToastKind.Error);
            }
        }
        finally
        {
            IsSyncing = false;
            OnPropertyChanged(nameof(HasSyncKey));
        }
    }

    private static async Task SyncNamespaceAsync<T>(
        string server,
        string syncKey,
        string deviceId,
        string ns,
        Func<T> getLocal,
        Func<T, (long Revision, long UpdatedAt)> getMeta,
        Action<T, long> applyState)
        where T : class
    {
        var remote = await SyncClient.GetBlobAsync<T>(server, syncKey, ns);
        var local = getLocal();
        var (localRev, localUpdated) = getMeta(local);

        if (remote?.Payload is not null)
        {
            var (_, remoteUpdated) = getMeta(remote.Payload);
            if (remoteUpdated > localUpdated)
            {
                applyState(remote.Payload, remote.Revision);
                return;
            }

            if (remoteUpdated == localUpdated && remote.Revision == localRev)
            {
                return;
            }

            localRev = remote.Revision;
        }

        var put = await SyncClient.PutBlobAsync(server, syncKey, ns, localRev, deviceId, local, force: false);
        if (put.Conflict && put.ServerPayload is not null)
        {
            var (_, serverUpdated) = getMeta(put.ServerPayload);
            if (serverUpdated >= localUpdated)
            {
                applyState(put.ServerPayload, put.Revision);
            }
            else
            {
                var forced = await SyncClient.PutBlobAsync(server, syncKey, ns, put.Revision, deviceId, local, force: true);
                applyState(local, forced.Revision);
            }
        }
        else if (!put.Conflict)
        {
            applyState(local, put.Revision);
        }
    }

    // ==================== 定时评估 & UI 刷新 ====================
    private void OnSecondTick()
    {
        if (_disposed)
        {
            return;
        }

        var ctdp = _ctdp.GetStateSnapshot();
        UpdateActiveSessionTick(ctdp);

        if (ctdp.ActiveSession is { Phase: "focus" })
        {
            UsageSample? sample = null;
            try
            {
                sample = _sampleProvider();
            }
            catch
            {
                // 忽略单次采样异常
            }

            var violation = _automation.EvaluateCtdpFocusGuard(ctdp, sample);
            if (violation is not null)
            {
                var detail = $"专注期间切入「{violation.AppName}」（分类：{violation.Category}）已达 {violation.ExceededSeconds} 秒";
                OpenVerdictPanel(
                    violation.ChainId,
                    violation.ChainName,
                    detail,
                    $"专注期间允许临时使用 {violation.AppName}",
                    violation.AppId);
                SystemNotificationRequested?.Invoke("CTDP 专注监考", $"{violation.ChainName}：{detail}");
                ToastRequested?.Invoke("触发专注监考", $"{detail}，请前往「自律」页完成二元裁决。", ToastKind.Warning);
            }
        }
    }

    private void EvaluateRsipAutomation(bool notify)
    {
        if (_disposed)
        {
            return;
        }

        var state = _rsip.GetStateSnapshot();
        _lastEvaluations = _automation.EvaluateRsipRules(state, _usageDatabase, DateTimeOffset.Now, out var alerts);
        foreach (var alert in alerts)
        {
            var isNew = _rsip.UpsertViolationAlert(alert);
            if (isNew && notify && !state.Watertight.Active)
            {
                SystemNotificationRequested?.Invoke($"RSIP 国策提醒：{alert.NodeTitle}", alert.Reason);
                ToastRequested?.Invoke($"国策触线：{alert.NodeTitle}", alert.Reason, ToastKind.Warning);
            }
        }

        RefreshRsipView();
    }

    private void OpenVerdictPanel(string chainId, string chainName, string detail, string defaultRule, string appId)
    {
        _verdictChainId = chainId;
        VerdictChainName = chainName;
        VerdictTriggerDetail = detail;
        VerdictRuleText = defaultRule;
        VerdictAllowedAppId = appId;

        HeirChainOptions.Clear();
        HeirChainOptions.Add(new OptionItem(string.Empty, "不使用储君（直接归零 #0）"));
        var state = _ctdp.GetStateSnapshot();
        foreach (var c in state.Chains.Where(c => c.Id != chainId && c.NodeCount > 0))
        {
            var tag = c.Role == "heir" ? "👑 储君" : "任务链";
            HeirChainOptions.Add(new OptionItem(c.Id, $"{tag} {c.Name}（可继承 #{c.NodeCount}）"));
        }

        SelectedHeirChainId = HeirChainOptions.FirstOrDefault(o => o.Label.StartsWith("👑"))?.Key ?? string.Empty;
        HasPendingVerdict = true;
    }

    public void RefreshAll()
    {
        OnPropertyChanged(nameof(HasSyncKey));
        RefreshCtdpView();
        RefreshRsipView();
        UpdateTemplatePreviews();
    }

    private void RefreshCtdpView()
    {
        var state = _ctdp.GetStateSnapshot();
        UpdateActiveSessionTick(state);

        Chains.Clear();
        Precedents.Clear();

        foreach (var chain in state.Chains)
        {
            var isActive = state.ActiveSession?.ChainId == chain.Id;
            var roleLabel = chain.Role switch
            {
                "elite" => "精英主链",
                "heir" => "储君链",
                _ => "普通链"
            };
            var iconKind = chain.Role switch
            {
                "elite" => MaterialDesignThemes.Wpf.PackIconKind.SwordCross,
                "heir" => MaterialDesignThemes.Wpf.PackIconKind.CrownOutline,
                _ => MaterialDesignThemes.Wpf.PackIconKind.Target
            };
            var guardSummary = chain.FocusGuard.Mode switch
            {
                "blacklist" => $"黑名单监考：{string.Join("/", chain.FocusGuard.Categories.Select(CategoryLabel))}（宽限 {chain.FocusGuard.GraceSeconds}s）",
                "whitelist" => $"白名单监考：仅允许 {string.Join("/", chain.FocusGuard.Categories.Select(CategoryLabel))}（宽限 {chain.FocusGuard.GraceSeconds}s）",
                _ => "未开启监考"
            };
            var bookingSummary = chain.BookingEnabled
                ? $"预约：{chain.BookingSignal}（{chain.BookingDelayMinutes}m  辅助链 #{chain.AuxNodeCount}）"
                : "直接启动（无预约辅助链）";

            var accent = chain.Role switch
            {
                "elite" => BrushFromHex("#4F8CFF"),
                "heir" => BrushFromHex("#E68A00"),
                _ => BrushFromHex("#2E9E6E")
            };

            Chains.Add(new CtdpChainDisplayItem(
                chain.Id,
                chain.Icon,
                iconKind,
                chain.Name,
                chain.UnitType,
                roleLabel,
                string.IsNullOrWhiteSpace(chain.SacredSeat) ? "未设置神圣座位仪式" : $"神圣座位：{chain.SacredSeat}",
                DisciplinePresets.FormatHierarchy(chain.NodeCount),
                $"单次 {chain.DurationMinutes} 分钟  最高 #{chain.BestNodeCount}  判例 {chain.Precedents.Count} 条",
                guardSummary,
                bookingSummary,
                chain.NodeCount,
                chain.Precedents.Count,
                chain.BookingEnabled,
                chain.AllowProbeMode,
                isActive,
                accent));

            foreach (var p in chain.Precedents)
            {
                var created = DateTimeOffset.FromUnixTimeMilliseconds(p.CreatedAt).ToLocalTime().ToString("MM-dd HH:mm", CultureInfo.InvariantCulture);
                Precedents.Add(new CtdpPrecedentDisplayItem(
                    chain.Id,
                    chain.Name,
                    p.Id,
                    p.RuleText,
                    string.IsNullOrWhiteSpace(p.AllowedAppId) ? "人工判例" : $"放行 {p.AllowedAppId}",
                    created));
            }
        }

        OnPropertyChanged(nameof(HasPrecedents));
        OnPropertyChanged(nameof(IsChainsEmpty));
    }

    private void UpdateActiveSessionTick(CtdpState state)
    {
        if (state.ActiveSession is not { } session)
        {
            HasActiveSession = false;
            IsActiveBooking = false;
            IsActiveProbe = false;
            IsActiveFocus = false;
            _activeChainId = string.Empty;
            return;
        }

        var chain = state.Chains.FirstOrDefault(c => c.Id == session.ChainId);
        if (chain is null)
        {
            HasActiveSession = false;
            return;
        }

        _activeChainId = chain.Id;
        HasActiveSession = true;
        IsActiveBooking = session.Phase == "booking";
        IsActiveProbe = session.Phase == "probe";
        IsActiveFocus = session.Phase == "focus";

        ActiveTitle = $"{chain.Name}  {DisciplinePresets.FormatHierarchy(chain.NodeCount)}";
        ActivePhaseBadge = session.Phase switch
        {
            "booking" => $"预约缓冲中  触发信号：{chain.BookingSignal}",
            "probe" => "侦查试探中（顺手可转正，随时可结束且不计断链）",
            _ => $"{chain.UnitType}  专注进行中"
        };
        ActiveSacredSeat = string.IsNullOrWhiteSpace(chain.SacredSeat) ? "专注当前节点，守住神圣座位" : $"神圣座位：{chain.SacredSeat}";

        var nowMs = DateTimeOffset.UtcNow.ToUnixTimeMilliseconds();
        var totalSec = Math.Max(1, session.DurationMinutes * 60);
        var elapsedSec = (int)Math.Max(0, (nowMs - session.StartedAt) / 1000);
        var remSec = Math.Max(0, totalSec - elapsedSec);

        ActiveCountdownText = $"{remSec / 60:00}:{remSec % 60:00}";
        ActiveProgressPercent = Math.Clamp(elapsedSec * 100.0 / totalSec, 0, 100);

        if (remSec == 0 && !_phaseFinishedNotified)
        {
            _phaseFinishedNotified = true;
            var title = session.Phase == "booking" ? "CTDP 预约到点" : "CTDP 专注单元时间到";
            var body = session.Phase == "booking"
                ? $"「{chain.Name}」预约倒计时已结束，请立即落座进入主链！"
                : $"「{chain.Name}」已完成预设时长，点击「完成节点」即可推进链长。";
            SystemNotificationRequested?.Invoke(title, body);
            ToastRequested?.Invoke(title, body, ToastKind.Success);
        }
    }

    private void RefreshRsipView()
    {
        var state = _rsip.GetStateSnapshot();
        var ordered = _rsip.GetOrderedTree();

        RsipActiveCount = state.Nodes.Count;
        RsipMaxDepth = ordered.Count == 0 ? 0 : ordered.Max(r => r.Depth) + 1;
        RsipStableDays = state.StableDays;
        RsipCanAddToday = _rsip.CanAddNodeToday();
        RsipDailyLimitHint = RsipCanAddToday
            ? "今日可新增 1 条国策节点"
            : "今日已新增节点（铁律冷却中；可关闭右侧开关进入快速建树模式）";

        SetProperty(ref _rsipStrictDailyOne, state.StrictDailyOneLimit, nameof(RsipStrictDailyOne));
        SetProperty(ref _watertightActive, state.Watertight.Active, nameof(WatertightActive));
        SetProperty(ref _watertightReason, state.Watertight.Reason, nameof(WatertightReason));

        ParentNodeOptions.Clear();
        ParentNodeOptions.Add(new OptionItem(string.Empty, "作为根国策（顶层）"));
        foreach (var row in ordered)
        {
            var indent = new string('　', row.Depth);
            ParentNodeOptions.Add(new OptionItem(row.Node.Id, $"{indent}↳ {row.Node.Title}"));
        }

        TreeRows.Clear();
        foreach (var row in ordered)
        {
            var n = row.Node;
            var typeLabel = n.NodeType switch
            {
                "semi_passive" => "半被动",
                "active" => "主动",
                "group" => "容错组",
                "watertight" => "隔舱",
                _ => "被动"
            };

            _lastEvaluations.TryGetValue(n.Id, out var eval);
            var hasRule = n.Rule.Enabled && n.Rule.Kind != "none";
            var (bg, fg) = (eval?.Status ?? "none") switch
            {
                "violated" => (BrushFromHex("#33D64550"), BrushFromHex("#FF6B75")),
                "warning" => (BrushFromHex("#33E68A00"), BrushFromHex("#FFB340")),
                "safe" => (BrushFromHex("#2A2E9E6E"), BrushFromHex("#4ADE9E")),
                _ => (BrushFromHex("#228899AA"), BrushFromHex("#9AA4B2"))
            };

            var faultBadge = n.FaultTolerance > 0
                ? $"容错 {Math.Max(0, n.FaultTolerance - n.FaultUsed)}/{n.FaultTolerance}"
                : string.Empty;

            TreeRows.Add(new RsipTreeDisplayItem(
                n.Id,
                n.Title,
                n.Description,
                typeLabel,
                string.IsNullOrWhiteSpace(n.AnchorTrigger) ? string.Empty : $"锚定触发：{n.AnchorTrigger}",
                !string.IsNullOrWhiteSpace(n.AnchorTrigger),
                new Thickness(row.Depth * 22, 0, 0, 10),
                BrushFromHex(n.ColorHex),
                $"已稳态 {n.ConsecutiveDays} 天",
                $"内化 Lv.{row.InternalizationLevel}  累计 {row.InternalizationDays} 天",
                row.DescendantCount > 0 ? $"连坐风险：{row.DescendantCount} 个子节点" : string.Empty,
                row.DescendantCount > 0,
                eval?.Summary ?? "手动国策",
                bg,
                fg,
                hasRule,
                faultBadge,
                !string.IsNullOrEmpty(faultBadge)));
        }

        PendingAlerts.Clear();
        foreach (var alert in state.PendingViolations.Where(v => !v.Dismissed))
        {
            PendingAlerts.Add(new RsipAlertDisplayItem(alert.NodeId, alert.NodeTitle, alert.Date, alert.Reason));
        }

        OnPropertyChanged(nameof(HasPendingAlerts));
        OnPropertyChanged(nameof(HasTreeRows));
        OnPropertyChanged(nameof(IsTreeEmpty));

        BuildRsipGraphLayout(state, ordered);
    }

    private void BuildRsipGraphLayout(RsipState state, IReadOnlyList<RsipTreeRow> ordered)
    {
        GraphNodes.Clear();
        GraphEdges.Clear();

        if (state.Nodes.Count == 0)
        {
            _selectedRsipNodeId = string.Empty;
            SelectedRsipNode = null;
            TreeCanvasWidth = 720;
            TreeCanvasHeight = 280;
            return;
        }

        if (string.IsNullOrWhiteSpace(_selectedRsipNodeId) ||
            state.Nodes.All(n => n.Id != _selectedRsipNodeId))
        {
            _selectedRsipNodeId = ordered.FirstOrDefault()?.Node.Id ?? state.Nodes[0].Id;
        }

        SelectedRsipNode = TreeRows.FirstOrDefault(r => r.Id == _selectedRsipNodeId);

        const double cardW = 220;
        const double cardH = 116;
        const double hGap = 30;
        const double vGap = 54;
        const double pad = 32;

        var byId = state.Nodes.ToDictionary(n => n.Id, StringComparer.Ordinal);
        var rowById = ordered.ToDictionary(r => r.Node.Id, StringComparer.Ordinal);
        var childrenMap = new Dictionary<string, List<RsipNode>>(StringComparer.Ordinal);
        foreach (var n in state.Nodes)
        {
            if (!string.IsNullOrWhiteSpace(n.ParentId) && byId.ContainsKey(n.ParentId))
            {
                if (!childrenMap.TryGetValue(n.ParentId, out var list))
                {
                    list = new List<RsipNode>();
                    childrenMap[n.ParentId] = list;
                }

                list.Add(n);
            }
        }

        var roots = state.Nodes
            .Where(n => string.IsNullOrWhiteSpace(n.ParentId) || !byId.ContainsKey(n.ParentId))
            .ToList();

        // 计算当前选中节点的整棵连坐子树，用于在 HoI4/Vic3 树图上高亮依赖链
        var selectedSubtree = new HashSet<string>(StringComparer.Ordinal);
        if (!string.IsNullOrWhiteSpace(_selectedRsipNodeId) && byId.ContainsKey(_selectedRsipNodeId))
        {
            var q = new Queue<string>();
            q.Enqueue(_selectedRsipNodeId);
            selectedSubtree.Add(_selectedRsipNodeId);
            while (q.Count > 0)
            {
                var cur = q.Dequeue();
                if (childrenMap.TryGetValue(cur, out var kids))
                {
                    foreach (var kid in kids)
                    {
                        if (selectedSubtree.Add(kid.Id))
                        {
                            q.Enqueue(kid.Id);
                        }
                    }
                }
            }
        }

        var subtreeWidths = new Dictionary<string, double>(StringComparer.Ordinal);
        var measuring = new HashSet<string>(StringComparer.Ordinal);

        double MeasureWidth(RsipNode node)
        {
            if (subtreeWidths.TryGetValue(node.Id, out var cached))
            {
                return cached;
            }

            if (!measuring.Add(node.Id))
            {
                return cardW;
            }

            if (!childrenMap.TryGetValue(node.Id, out var kids) || kids.Count == 0)
            {
                subtreeWidths[node.Id] = cardW;
                return cardW;
            }

            double total = 0;
            for (var i = 0; i < kids.Count; i++)
            {
                total += MeasureWidth(kids[i]);
                if (i > 0)
                {
                    total += hGap;
                }
            }

            var w = Math.Max(cardW, total);
            subtreeWidths[node.Id] = w;
            return w;
        }

        var positions = new Dictionary<string, (double X, double Y)>(StringComparer.Ordinal);
        var placed = new HashSet<string>(StringComparer.Ordinal);
        var maxDepth = 0;

        void Place(RsipNode node, double leftX, int depth)
        {
            if (!placed.Add(node.Id))
            {
                return;
            }

            maxDepth = Math.Max(maxDepth, depth);
            var myWidth = MeasureWidth(node);
            var x = leftX + (myWidth - cardW) / 2.0;
            var y = pad + depth * (cardH + vGap);
            positions[node.Id] = (x, y);

            if (childrenMap.TryGetValue(node.Id, out var kids) && kids.Count > 0)
            {
                var childrenTotal = kids.Sum(MeasureWidth) + hGap * (kids.Count - 1);
                var cursorX = leftX + Math.Max(0, (myWidth - childrenTotal) / 2.0);
                foreach (var kid in kids)
                {
                    var kw = MeasureWidth(kid);
                    Place(kid, cursorX, depth + 1);
                    cursorX += kw + hGap;
                }
            }
        }

        var forestX = pad;
        foreach (var root in roots)
        {
            var rw = MeasureWidth(root);
            Place(root, forestX, 0);
            forestX += rw + hGap * 1.5;
        }

        foreach (var orphan in state.Nodes.Where(n => !placed.Contains(n.Id)))
        {
            Place(orphan, forestX, 0);
            forestX += cardW + hGap;
        }

        var totalW = positions.Count == 0 ? 720 : positions.Values.Max(p => p.X) + cardW + pad;
        var totalH = (maxDepth + 1) * (cardH + vGap) - vGap + pad * 2;
        TreeCanvasWidth = Math.Max(720, totalW);
        TreeCanvasHeight = Math.Max(320, totalH);

        // 先构建所有直角折线连线（HoI4 / Vic3 风格）
        foreach (var (parentId, kids) in childrenMap)
        {
            if (!positions.TryGetValue(parentId, out var pPos))
            {
                continue;
            }

            var pNode = byId[parentId];
            var pCenterX = pPos.X + cardW / 2.0;
            var pBottomY = pPos.Y + cardH;
            var midY = pBottomY + vGap / 2.0;

            foreach (var kid in kids)
            {
                if (!positions.TryGetValue(kid.Id, out var cPos))
                {
                    continue;
                }

                var cCenterX = cPos.X + cardW / 2.0;
                var cTopY = cPos.Y;

                var lineGeo = new StreamGeometry();
                using (var ctx = lineGeo.Open())
                {
                    ctx.BeginFigure(new System.Windows.Point(pCenterX, pBottomY), false, false);
                    ctx.LineTo(new System.Windows.Point(pCenterX, midY), true, true);
                    ctx.LineTo(new System.Windows.Point(cCenterX, midY), true, true);
                    ctx.LineTo(new System.Windows.Point(cCenterX, cTopY - 5), true, true);
                }

                lineGeo.Freeze();

                var arrowGeo = new StreamGeometry();
                using (var ctx = arrowGeo.Open())
                {
                    ctx.BeginFigure(new System.Windows.Point(cCenterX, cTopY), true, true);
                    ctx.LineTo(new System.Windows.Point(cCenterX - 5, cTopY - 8), true, true);
                    ctx.LineTo(new System.Windows.Point(cCenterX + 5, cTopY - 8), true, true);
                }

                arrowGeo.Freeze();

                var pal = ActiveRsipPalette;
                _lastEvaluations.TryGetValue(kid.Id, out var kidEval);
                var willPruneEdge = _hasPendingPrune && _pendingPruneIds.Contains(kid.Id);
                var inSelectedBranch = selectedSubtree.Contains(parentId) && selectedSubtree.Contains(kid.Id);
                var strokeHex = willPruneEdge || kidEval?.Status == "violated"
                    ? "#DC2626"
                    : (inSelectedBranch ? pal.Line : pal.LineMuted);
                var strokeBrush = BrushFromHex(strokeHex, willPruneEdge || inSelectedBranch || kidEval?.Status == "violated" ? 1.0 : 0.85);

                GraphEdges.Add(new RsipGraphEdgeItem(
                    lineGeo,
                    arrowGeo,
                    strokeBrush,
                    willPruneEdge || inSelectedBranch ? 2.4 : 1.8,
                    pCenterX - 3.5,
                    pBottomY - 3.5));
            }
        }

        // 再放置每个国策节点勋章卡片（采用独立高对比 RSIP 主题 + 清晰实线边框 + 连坐剪枝标红）
        var themePal = ActiveRsipPalette;
        foreach (var row in ordered)
        {
            var n = row.Node;
            if (!positions.TryGetValue(n.Id, out var pos))
            {
                continue;
            }

            var isSelected = n.Id == _selectedRsipNodeId;
            var willPrune = _hasPendingPrune && _pendingPruneIds.Contains(n.Id);
            var inSubtree = !isSelected && selectedSubtree.Contains(n.Id);
            _lastEvaluations.TryGetValue(n.Id, out var eval);

            var (typeIconKind, typeBadge) = n.NodeType switch
            {
                "semi_passive" => (MaterialDesignThemes.Wpf.PackIconKind.Anchor, "锚定"),
                "active" => (MaterialDesignThemes.Wpf.PackIconKind.LightningBoltOutline, "主动"),
                "group" => (MaterialDesignThemes.Wpf.PackIconKind.LayersOutline, "容错组"),
                "watertight" => (MaterialDesignThemes.Wpf.PackIconKind.ShieldLockOutline, "隔舱"),
                _ => (MaterialDesignThemes.Wpf.PackIconKind.ShieldOutline, "被动")
            };

            var (dotHex, statusText) = (eval?.Status ?? "none") switch
            {
                "violated" => ("#DC2626", "触线待裁决"),
                "warning" => ("#D97706", "接近上限"),
                "safe" => ("#1E7A4C", "自动监控合规"),
                _ => (themePal.Muted, "手动打卡")
            };

            var borderHex = willPrune || eval?.Status == "violated"
                ? "#DC2626"
                : (isSelected ? themePal.NodeBorderActive : (inSubtree ? themePal.Accent : themePal.NodeBorder));
            var cardBgHex = willPrune
                ? themePal.PruneBg
                : (isSelected ? themePal.NodeBgActive : themePal.NodeBg);

            var internPct = InternalizationProgressPercent(row.InternalizationDays);
            var shortDesc = string.IsNullOrWhiteSpace(n.Description)
                ? (string.IsNullOrWhiteSpace(n.AnchorTrigger) ? "点击查看详情或向下扩展子国策" : $"锚定：{n.AnchorTrigger}")
                : n.Description;

            var faultBadge = n.FaultTolerance > 0
                ? $"容错 {Math.Max(0, n.FaultTolerance - n.FaultUsed)}/{n.FaultTolerance}"
                : string.Empty;

            GraphNodes.Add(new RsipGraphNodeItem(
                n.Id,
                pos.X,
                pos.Y,
                cardW,
                cardH,
                n.Title,
                shortDesc,
                typeIconKind,
                typeBadge,
                BrushFromHex(willPrune ? "#DC2626" : themePal.Accent),
                BrushFromHex(willPrune ? "#DC2626" : themePal.Accent, isSelected || willPrune ? 0.16 : 0.08),
                BrushFromHex(borderHex, 1.0),
                new Thickness(willPrune || isSelected ? 2.2 : 1.5),
                BrushFromHex(willPrune ? "#DC2626" : dotHex),
                statusText,
                $"稳态 {n.ConsecutiveDays}d",
                $"内化 Lv.{row.InternalizationLevel}  {row.InternalizationDays}天",
                internPct,
                row.DescendantCount > 0 ? $"连坐 {row.DescendantCount}" : string.Empty,
                row.DescendantCount > 0,
                faultBadge,
                !string.IsNullOrEmpty(faultBadge),
                isSelected,
                BrushFromHex(cardBgHex),
                BrushFromHex(themePal.Text),
                BrushFromHex(themePal.Muted),
                willPrune));
        }
    }

    private static double InternalizationProgressPercent(int days)
    {
        var thresholds = new[] { 0, 3, 10, 21, 35, 60 };
        for (var i = 0; i < thresholds.Length - 1; i++)
        {
            if (days < thresholds[i + 1])
            {
                return Math.Clamp((days - thresholds[i]) * 100.0 / (thresholds[i + 1] - thresholds[i]), 4, 100);
            }
        }

        return 100;
    }

    private void LoadSyncSettingsFromEngines()
    {
        var ctdp = _ctdp.GetStateSnapshot();
        var rsip = _rsip.GetStateSnapshot();
        _ctdpSyncToRoom = ctdp.SyncToRoomStatus;
        _ctdpTemplateFocus = ctdp.StatusTemplateFocus;
        _ctdpTemplateBooking = ctdp.StatusTemplateBooking;
        _rsipSyncToRoom = rsip.SyncToRoomStatus;
        _rsipTemplate = rsip.StatusTemplate;
        _rsipStrictDailyOne = rsip.StrictDailyOneLimit;
    }

    private void UpdateTemplatePreviews()
    {
        var now = DateTimeOffset.UtcNow.ToUnixTimeMilliseconds();
        var ctdpStatus = System.Text.Json.JsonSerializer.SerializeToElement(new
        {
            layout = "inline",
            separator = " | ",
            blocks = new object[]
            {
                new
                {
                    type = "ctdp",
                    template = string.IsNullOrWhiteSpace(_ctdpTemplateFocus) ? StatusComposer.CtdpTemplate : _ctdpTemplateFocus,
                    data = new
                    {
                        chainName = "深度专注主链",
                        unitType = "突击",
                        nodeCount = 12,
                        phase = "focus",
                        startedAt = DateTimeOffset.UtcNow.AddMinutes(-18).ToUnixTimeMilliseconds(),
                        durationMinutes = 45
                    }
                }
            }
        });
        CtdpPreviewText = StatusRenderer.Render(ctdpStatus, now, s => s);

        var rsipStatus = System.Text.Json.JsonSerializer.SerializeToElement(new
        {
            layout = "inline",
            separator = " | ",
            blocks = new object[]
            {
                new
                {
                    type = "rsip",
                    template = string.IsNullOrWhiteSpace(_rsipTemplate) ? StatusComposer.RsipTemplate : _rsipTemplate,
                    data = new
                    {
                        activeNodes = Math.Max(3, _rsipActiveCount),
                        maxDepth = Math.Max(2, _rsipMaxDepth),
                        stableDays = Math.Max(7, _rsipStableDays),
                        topNode = TreeRows.FirstOrDefault()?.Title ?? "电子宵禁"
                    }
                }
            }
        });
        RsipPreviewText = StatusRenderer.Render(rsipStatus, now, s => s);
    }

    private static List<string> SplitKeywords(string? raw) =>
        string.IsNullOrWhiteSpace(raw)
            ? new List<string>()
            : raw.Split(new[] { ',', '，', ';', '；', '\n' }, StringSplitOptions.RemoveEmptyEntries)
                .Select(s => s.Trim())
                .Where(s => s.Length > 0)
                .Distinct(StringComparer.OrdinalIgnoreCase)
                .ToList();

    private static string CategoryLabel(string key) =>
        DisciplinePresets.AppCategories.FirstOrDefault(c => string.Equals(c.Key, key, StringComparison.OrdinalIgnoreCase)).Label ?? key;

    private static MediaBrush BrushFromHex(string hex, double opacity = 1.0)
    {
        try
        {
            var color = (MediaColor)MediaColorConverter.ConvertFromString(hex);
            if (opacity < 0.999)
            {
                color = MediaColor.FromArgb((byte)Math.Clamp(opacity * 255, 0, 255), color.R, color.G, color.B);
            }

            var brush = new SolidBrush(color);
            brush.Freeze();
            return brush;
        }
        catch
        {
            var fallback = new SolidBrush(MediaColor.FromRgb(0x4F, 0x8C, 0xFF));
            fallback.Freeze();
            return fallback;
        }
    }

    private void ScheduleAutoSync()
    {
        if (_disposed || _applyingRemoteState || !HasSyncKey)
        {
            return;
        }

        _autoSyncDebounce.Stop();
        _autoSyncDebounce.Start();
    }

    public void Dispose()
    {
        if (_disposed)
        {
            return;
        }

        _disposed = true;
        _secondTimer.Stop();
        _rsipEvalTimer.Stop();
        _autoSyncDebounce.Stop();
        _autoSyncPollTimer.Stop();
    }
}
