namespace NineMRoom.Client.Core;

public sealed record FocusTimer(string Mode, long StartedAt, int DurationMinutes);

public sealed record CtdpStatusSnapshot(
    string ChainName,
    string UnitType,
    int NodeCount,
    string Phase,
    long StartedAt,
    int DurationMinutes,
    string Template);

public sealed record RsipStatusSnapshot(
    int ActiveNodes,
    int MaxDepth,
    int StableDays,
    string TopNode,
    string Template);

public sealed class StatusBlockRule
{
    public string Type { get; set; } = string.Empty;

    public bool Enabled { get; set; } = true;

    public string Template { get; set; } = string.Empty;
}

public static class StatusLayouts
{
    public static List<StatusBlockRule> Default() => new()
    {
        new() { Type = "app", Enabled = true, Template = StatusComposer.AppTemplate },
        new() { Type = "media", Enabled = true, Template = StatusComposer.MediaTemplate },
        new() { Type = "timer", Enabled = true, Template = StatusComposer.TimerTemplate },
        new() { Type = "todo", Enabled = true, Template = StatusComposer.TodoTemplate },
        new() { Type = "ctdp", Enabled = true, Template = StatusComposer.CtdpTemplate },
        new() { Type = "rsip", Enabled = true, Template = StatusComposer.RsipTemplate }
    };

    public static string Label(string type) => type switch
    {
        "app" => "应用",
        "media" => "音乐",
        "timer" => "计时",
        "todo" => "待办",
        "ctdp" => "任务链",
        "rsip" => "国策树",
        "text" => "自定义",
        _ => type
    };
}

public static class StatusComposer
{
    public const string AppTemplate = "📡 {app}";
    public const string MediaTemplate = "🎶{title} - {artist} {progress}";
    public const string TimerTemplate = "⏱ {remaining}";
    public const string TodoTemplate = "📚 {todo}";
    public const string CtdpTemplate = "⛓️ {chain} #{node} {remaining}";
    public const string RsipTemplate = "🌳 国策 {nodes} 节点 · 稳态 {days} 天";

    public static object Compose(
        AppMatch app,
        MediaInfo? media,
        TimeSpan idle,
        long bootTimeMs,
        FocusTimer? timer = null,
        string? todo = null,
        string? commandOutput = null,
        IReadOnlyList<StatusBlockRule>? layout = null,
        string? appName = null,
        string? windowTitle = null,
        CtdpStatusSnapshot? ctdp = null,
        RsipStatusSnapshot? rsip = null)
    {
        var rules = layout is { Count: > 0 } ? layout : StatusLayouts.Default();
        var blocks = new List<object>();

        foreach (var rule in rules)
        {
            if (!rule.Enabled)
            {
                continue;
            }

            var block = BuildBlock(rule, app, media, idle, bootTimeMs, timer, todo, commandOutput, appName, windowTitle, ctdp, rsip);
            if (block is not null)
            {
                blocks.Add(block);
            }
        }

        // 若用户开启了 CTDP / RSIP 房间状态同步但布局里还没显式放该块，自动附带到末尾（受服务端 8 块上限约束）。
        if (ctdp is not null && blocks.Count < 8 && rules.All(r => r.Type != "ctdp"))
        {
            blocks.Add(BuildCtdpBlock(ctdp, ctdp.Template));
        }

        if (rsip is not null && blocks.Count < 8 && rules.All(r => r.Type != "rsip"))
        {
            blocks.Add(BuildRsipBlock(rsip, rsip.Template));
        }

        return new
        {
            layout = "inline",
            separator = " | ",
            blocks
        };
    }

    private static object? BuildBlock(
        StatusBlockRule rule,
        AppMatch app,
        MediaInfo? media,
        TimeSpan idle,
        long bootTimeMs,
        FocusTimer? timer,
        string? todo,
        string? commandOutput,
        string? appName,
        string? windowTitle,
        CtdpStatusSnapshot? ctdp,
        RsipStatusSnapshot? rsip)
    {
        var template = string.IsNullOrWhiteSpace(rule.Template) ? null : rule.Template;

        switch (rule.Type)
        {
            case "app":
            {
                var appTemplate = template ?? AppTemplate;
                var title = windowTitle?.Trim() ?? string.Empty;
                const string titleSuffix = "：{title}";
                if (title.Length > 0 &&
                    !appTemplate.Contains("{title}", StringComparison.OrdinalIgnoreCase) &&
                    appTemplate.Length + titleSuffix.Length <= 80)
                {
                    // 窗口标题直接接在应用状态后面，不再单独占一行。
                    appTemplate += titleSuffix;
                }

                return new
                {
                    id = "app",
                    type = "app",
                    template = appTemplate,
                    data = new
                    {
                        appId = app.Id,
                        category = app.Category,
                        name = string.IsNullOrWhiteSpace(appName) ? app.Name : appName,
                        title,
                        idleSeconds = (int)idle.TotalSeconds
                    }
                };
            }

            case "media" when media is { Title.Length: > 0 }:
                return new
                {
                    id = "media",
                    type = "media",
                    template = template ?? MediaTemplate,
                    data = new
                    {
                        title = media.Title,
                        artist = media.Artist,
                        isPlaying = media.IsPlaying,
                        positionMs = (long)media.PositionMs,
                        durationMs = (long)media.DurationMs,
                        sampledAt = media.SampledAt
                    }
                };

            case "timer" when timer is not null:
                return new
                {
                    id = "timer",
                    type = "timer",
                    template = template ?? TimerTemplate,
                    data = new
                    {
                        mode = timer.Mode,
                        startedAt = timer.StartedAt,
                        durationMinutes = timer.DurationMinutes
                    }
                };

            case "todo" when !string.IsNullOrWhiteSpace(todo):
                return new
                {
                    id = "todo",
                    type = "todo",
                    template = template ?? TodoTemplate,
                    data = new { text = todo.Trim() }
                };

            case "ctdp" when ctdp is not null:
                return BuildCtdpBlock(ctdp, template ?? ctdp.Template);

            case "rsip" when rsip is not null:
                return BuildRsipBlock(rsip, template ?? rsip.Template);

            case "text" when !string.IsNullOrWhiteSpace(rule.Template):
                return new
                {
                    id = "text",
                    type = "text",
                    template = rule.Template,
                    data = new { text = rule.Template }
                };

            default:
                return null;
        }
    }

    private static object BuildCtdpBlock(CtdpStatusSnapshot ctdp, string? template) => new
    {
        id = "ctdp",
        type = "ctdp",
        template = string.IsNullOrWhiteSpace(template) ? CtdpTemplate : template,
        data = new
        {
            chainName = ctdp.ChainName,
            unitType = ctdp.UnitType,
            nodeCount = ctdp.NodeCount,
            phase = ctdp.Phase,
            startedAt = ctdp.StartedAt,
            durationMinutes = ctdp.DurationMinutes
        }
    };

    private static object BuildRsipBlock(RsipStatusSnapshot rsip, string? template) => new
    {
        id = "rsip",
        type = "rsip",
        template = string.IsNullOrWhiteSpace(template) ? RsipTemplate : template,
        data = new
        {
            activeNodes = rsip.ActiveNodes,
            maxDepth = rsip.MaxDepth,
            stableDays = rsip.StableDays,
            topNode = rsip.TopNode
        }
    };

    public static string Mode(TimeSpan idle) =>
        idle >= TimeSpan.FromMinutes(5) ? "away" : "focusing";
}
