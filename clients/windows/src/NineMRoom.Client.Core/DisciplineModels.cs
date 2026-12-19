using System.Text.Json.Serialization;

namespace NineMRoom.Client.Core;

public sealed class CtdpState
{
    public int Version { get; set; } = 1;
    public long SyncRevision { get; set; }
    public long UpdatedAt { get; set; }
    public bool SyncToRoomStatus { get; set; } = true;
    public string StatusTemplateFocus { get; set; } = StatusComposer.CtdpTemplate;
    public string StatusTemplateBooking { get; set; } = "⏳ 预约 {chain} {remaining}";
    public List<CtdpChain> Chains { get; set; } = new();
    public CtdpActiveSession? ActiveSession { get; set; }
    public List<CtdpLogEntry> Logs { get; set; } = new();
}

public sealed class CtdpChain
{
    public string Id { get; set; } = Guid.NewGuid().ToString("N")[..10];
    public string Name { get; set; } = "核心专注链";
    public string Icon { get; set; } = "⚔️";
    public string UnitType { get; set; } = "突击";
    public string Role { get; set; } = "elite"; // elite | normal | heir
    public string SacredSeat { get; set; } = "坐上书桌椅，深呼吸 3 次并收起手机";
    public int DurationMinutes { get; set; } = 45;
    public bool AllowProbeMode { get; set; } = true;
    public int ProbeMinutes { get; set; } = 5;
    public bool BookingEnabled { get; set; } = true;
    public string BookingSignal { get; set; } = "打一个响指";
    public int BookingDelayMinutes { get; set; } = 15;
    public int NodeCount { get; set; }
    public int AuxNodeCount { get; set; }
    public int BestNodeCount { get; set; }
    public CtdpFocusGuard FocusGuard { get; set; } = new();
    public List<CtdpPrecedent> Precedents { get; set; } = new();
}

public sealed class CtdpFocusGuard
{
    public string Mode { get; set; } = "blacklist"; // off | blacklist | whitelist
    public List<string> Categories { get; set; } = new() { "game", "media", "social" };
    public List<string> AppKeywords { get; set; } = new();
    public int GraceSeconds { get; set; } = 15;
}

public sealed class CtdpPrecedent
{
    public string Id { get; set; } = Guid.NewGuid().ToString("N")[..8];
    public string RuleText { get; set; } = string.Empty;
    public string? AllowedAppId { get; set; }
    public long CreatedAt { get; set; } = DateTimeOffset.UtcNow.ToUnixTimeMilliseconds();
}

public sealed class CtdpActiveSession
{
    public string ChainId { get; set; } = string.Empty;
    public string Phase { get; set; } = "focus"; // focus | booking | probe
    public long StartedAt { get; set; }
    public int DurationMinutes { get; set; }
}

public sealed class CtdpLogEntry
{
    public long Timestamp { get; set; }
    public string ChainId { get; set; } = string.Empty;
    public string ChainName { get; set; } = string.Empty;
    public string EventType { get; set; } = string.Empty; // complete | booking_convert | probe_promote | probe_exit | break | heir_inherit | precedent | cancel
    public string Detail { get; set; } = string.Empty;
}

public sealed record CtdpViolationEvent(
    string ChainId,
    string ChainName,
    string AppId,
    string AppName,
    string Category,
    int ExceededSeconds);

public sealed class RsipState
{
    public int Version { get; set; } = 1;
    public long SyncRevision { get; set; }
    public long UpdatedAt { get; set; }
    public bool SyncToRoomStatus { get; set; } = true;
    public string StatusTemplate { get; set; } = StatusComposer.RsipTemplate;
    public bool StrictDailyOneLimit { get; set; } = true;
    public string LastAddedDate { get; set; } = string.Empty;
    public int StableDays { get; set; }
    public string LastSettledDate { get; set; } = string.Empty;
    public RsipWatertightState Watertight { get; set; } = new();
    public List<RsipNode> Nodes { get; set; } = new();
    public Dictionary<string, int> Internalization { get; set; } = new(StringComparer.Ordinal);
    public List<RsipViolationAlert> PendingViolations { get; set; } = new();
    public List<RsipCollapseLog> CollapseLogs { get; set; } = new();
}

public sealed class RsipWatertightState
{
    public bool Active { get; set; }
    public string Reason { get; set; } = string.Empty;
    public long StartedAt { get; set; }
}

public sealed class RsipNode
{
    public string Id { get; set; } = Guid.NewGuid().ToString("N")[..10];
    public string? ParentId { get; set; }
    public string Title { get; set; } = string.Empty;
    public string Description { get; set; } = string.Empty;
    public string NodeType { get; set; } = "passive"; // passive | semi_passive | active | group | watertight
    public string AnchorTrigger { get; set; } = string.Empty;
    public string ColorHex { get; set; } = "#4F8CFF";
    public int FaultTolerance { get; set; }
    public int FaultUsed { get; set; }
    public string CreatedDate { get; set; } = string.Empty;
    public int ConsecutiveDays { get; set; }
    public RsipAutomationRule Rule { get; set; } = new();
}

public sealed class RsipAutomationRule
{
    public string Kind { get; set; } = "none"; // none | time_window_ban | post_unlock_ban | daily_category_cap
    public bool Enabled { get; set; }
    public int StartMinute { get; set; } = 23 * 60 + 30;
    public int EndMinute { get; set; } = 7 * 60;
    public int PostUnlockMinutes { get; set; } = 30;
    public int WakeWindowStartMinute { get; set; } = 4 * 60; // 默认凌晨 04:00 起算，避免熬夜过 0 点误触发
    public int MinSleepGapMinutes { get; set; } = 180;       // 连续空闲/息屏 >= 3 小时动态识别为今日真正醒来
    public int DailyCapMinutes { get; set; } = 30;
    public List<string> Categories { get; set; } = new() { "game", "media" };
    public List<string> AppKeywords { get; set; } = new();
    public int GraceSeconds { get; set; } = 30;
}

public sealed class RsipViolationAlert
{
    public string NodeId { get; set; } = string.Empty;
    public string NodeTitle { get; set; } = string.Empty;
    public string Date { get; set; } = string.Empty;
    public string Reason { get; set; } = string.Empty;
    public long ObservedSeconds { get; set; }
    public long DetectedAt { get; set; }
    public bool Dismissed { get; set; }
}

public sealed class RsipCollapseLog
{
    public long Timestamp { get; set; }
    public string TriggerNodeTitle { get; set; } = string.Empty;
    public string Reason { get; set; } = string.Empty;
    public List<string> RemovedTitles { get; set; } = new();
    public bool AbsorbedByFaultTolerance { get; set; }
}

public sealed record RsipRuleEvaluation(
    string NodeId,
    string Status, // none | safe | warning | violated
    long ObservedSeconds,
    long LimitSeconds,
    string Summary);

public sealed record RsipNodePreset(
    string Id,
    string Label,
    string Title,
    string Description,
    string NodeType,
    string AnchorTrigger,
    string ColorHex,
    int FaultTolerance,
    RsipAutomationRule Rule);

public sealed record CtdpChainPreset(
    string Id,
    string Label,
    string Name,
    string Icon,
    string UnitType,
    string Role,
    string SacredSeat,
    int DurationMinutes,
    int ProbeMinutes,
    string BookingSignal,
    int BookingDelayMinutes,
    CtdpFocusGuard FocusGuard);

public static class DisciplinePresets
{
    public static readonly IReadOnlyList<string> UnitTypes = new[]
    {
        "突击", "侦查", "指挥", "特勤", "工程", "炊事", "潜行", "学术"
    };

    public static readonly IReadOnlyList<(string Key, string Label)> ChainRoles = new[]
    {
        ("elite", "精英主链"),
        ("normal", "普通任务链"),
        ("heir", "储君继承链")
    };

    public static readonly IReadOnlyList<(string Key, string Label)> NodeTypes = new[]
    {
        ("passive", "被动国策"),
        ("semi_passive", "半被动（锚定触发）"),
        ("active", "主动国策"),
        ("group", "容错国策组"),
        ("watertight", "水密隔舱")
    };

    public static readonly IReadOnlyList<(string Key, string Label)> RuleKinds = new[]
    {
        ("none", "纯手动打卡（无自动检测）"),
        ("time_window_ban", "时段禁令（如 23:30–07:00）"),
        ("post_unlock_ban", "醒后 / 开机禁令（如前 30 分钟）"),
        ("daily_category_cap", "每日分类 / 应用时长上限")
    };

    public static readonly IReadOnlyList<(string Key, string Label)> AppCategories = new[]
    {
        ("game", "游戏"),
        ("media", "影音"),
        ("social", "社交"),
        ("browser", "浏览器"),
        ("life", "生活"),
        ("dev", "开发"),
        ("study", "学习"),
        ("docs", "文档"),
        ("design", "设计"),
        ("other", "其他")
    };

    public static readonly IReadOnlyList<string> NodeColors = new[]
    {
        "#4F8CFF", "#2E9E6E", "#E68A00", "#D64550", "#8B5CF6", "#0097A7", "#E05A9F"
    };

    public static IReadOnlyList<CtdpChainPreset> CtdpPresets() => new[]
    {
        new CtdpChainPreset(
            "deep-work", "深度主链 45m",
            "深度专注主链", "⚔️", "突击", "elite",
            "坐上书桌椅，深呼吸 3 次并收起手机",
            45, 5, "打一个响指", 15,
            new CtdpFocusGuard { Mode = "blacklist", Categories = new() { "game", "media", "social" }, GraceSeconds = 15 }),
        new CtdpChainPreset(
            "heir-chain", "储君链 30m",
            "轻量维护储君链", "👑", "指挥", "heir",
            "打开任务清单，整理今天最关键的一件事",
            30, 5, "喝一口温水", 10,
            new CtdpFocusGuard { Mode = "blacklist", Categories = new() { "game", "media" }, GraceSeconds = 20 })
    };

    public static IReadOnlyList<RsipNodePreset> RsipPresets() => new[]
    {
        new RsipNodePreset(
            "first-strike", "先发制人（醒后30m禁娱乐）",
            "先发制人", "开机/起床后前 30 分钟不触碰游戏与娱乐影音",
            "passive", "", "#4F8CFF", 0,
            new RsipAutomationRule
            {
                Kind = "post_unlock_ban",
                Enabled = true,
                PostUnlockMinutes = 30,
                Categories = new() { "game", "media" },
                GraceSeconds = 30
            }),
        new RsipNodePreset(
            "digital-curfew", "电子宵禁（23:30–07:00）",
            "电子宵禁", "23:30 至次日 07:00 不打开游戏与影音，保护睡眠",
            "passive", "", "#8B5CF6", 0,
            new RsipAutomationRule
            {
                Kind = "time_window_ban",
                Enabled = true,
                StartMinute = 23 * 60 + 30,
                EndMinute = 7 * 60,
                Categories = new() { "game", "media" },
                GraceSeconds = 30
            })
    };

    public static string FormatHierarchy(int nodeCount)
    {
        if (nodeCount <= 0)
        {
            return "#0";
        }

        // 3×3 层级表示：每 3 个一级成 1 个二级(##)，每 9 个成 1 个三级(###)，每 27 个成 1 个四级(####)
        var n = nodeCount;
        var l4 = n / 27;
        n %= 27;
        var l3 = n / 9;
        n %= 9;
        var l2 = n / 3;
        var l1 = n % 3;

        var parts = new List<string>();
        if (l4 > 0) parts.Add($"####×{l4}");
        if (l3 > 0) parts.Add($"###×{l3}");
        if (l2 > 0) parts.Add($"##×{l2}");
        if (l1 > 0) parts.Add($"#×{l1}");
        return $"#{nodeCount} ({string.Join(" · ", parts)})";
    }

    public static int InternalizationLevel(int totalDays) => totalDays switch
    {
        >= 60 => 5,
        >= 35 => 4,
        >= 21 => 3,
        >= 10 => 2,
        >= 3 => 1,
        _ => 0
    };

    public static string FormatMinuteOfDay(int minuteOfDay)
    {
        var normalized = ((minuteOfDay % 1440) + 1440) % 1440;
        return $"{normalized / 60:00}:{normalized % 60:00}";
    }

    public static bool TryParseMinuteOfDay(string text, out int minuteOfDay)
    {
        minuteOfDay = 0;
        if (string.IsNullOrWhiteSpace(text))
        {
            return false;
        }

        var parts = text.Trim().Split(':');
        if (parts.Length != 2 ||
            !int.TryParse(parts[0], out var h) ||
            !int.TryParse(parts[1], out var m) ||
            h is < 0 or > 23 ||
            m is < 0 or > 59)
        {
            return false;
        }

        minuteOfDay = h * 60 + m;
        return true;
    }
}
