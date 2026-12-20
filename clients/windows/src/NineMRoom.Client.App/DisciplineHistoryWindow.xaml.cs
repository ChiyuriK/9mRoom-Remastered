using System.Windows;
using System.Windows.Input;
using System.Windows.Media;
using NineMRoom.Client.Core;
using MediaBrush = System.Windows.Media.Brush;
using MediaColor = System.Windows.Media.Color;
using MediaColorConverter = System.Windows.Media.ColorConverter;

namespace NineMRoom.Client.App;

public partial class DisciplineHistoryWindow : Window
{
    public DisciplineHistoryWindow(CtdpState ctdp, RsipState rsip)
    {
        InitializeComponent();
        Populate(ctdp, rsip);
    }

    private void Populate(CtdpState ctdp, RsipState rsip)
    {
        var completedFromLogs = ctdp.Logs.Count(l =>
            l.EventType is "complete" or "booking_convert" or "probe_promote");
        var completedFloor = ctdp.Chains.Sum(c => Math.Max(c.BestNodeCount, c.NodeCount));
        var totalUnits = Math.Max(completedFromLogs, completedFloor);
        var bestChain = ctdp.Chains.Count > 0
            ? ctdp.Chains.Max(c => Math.Max(c.BestNodeCount, c.NodeCount))
            : 0;
        var totalInternDays = rsip.Internalization.Values.Sum();

        KpiTotalUnits.Text = $"{totalUnits} 节";
        KpiBestChain.Text = $"#{bestChain}";
        KpiStableDays.Text = $"{rsip.StableDays} 天";
        KpiInternalDays.Text = $"{totalInternDays} 天";

        TabCtdpLabel.Text = $"任务链日志 ({ctdp.Logs.Count})";
        TabRsipLabel.Text = $"国策剪枝复盘 ({rsip.CollapseLogs.Count})";

        // 1. 任务链纪录榜
        var chainItems = ctdp.Chains
            .OrderByDescending(c => Math.Max(c.BestNodeCount, c.NodeCount))
            .ThenByDescending(c => c.NodeCount)
            .Select(c =>
            {
                var best = Math.Max(c.BestNodeCount, c.NodeCount);
                var ratio = best > 0 ? Math.Clamp((double)c.NodeCount / best * 100.0, 0, 100) : 0;
                var role = c.Role switch
                {
                    "elite" => "精英主链",
                    "heir" => "储君链",
                    _ => "普通链",
                };
                return new ChainRecordRow(
                    c.Name,
                    role,
                    $"当前 #{c.NodeCount} · 最高 #{best}",
                    ratio,
                    $"单节 {c.DurationMinutes} 分钟 · 生效判例 {c.Precedents.Count} 条");
            })
            .ToList();

        ChainRecordsList.ItemsSource = chainItems;
        EmptyChainsHint.Visibility = chainItems.Count == 0 ? Visibility.Visible : Visibility.Collapsed;

        // 2. 国策内化成长榜
        var activeTitles = new HashSet<string>(
            rsip.Nodes.Select(n => n.Title),
            StringComparer.Ordinal);
        var internItems = rsip.Internalization
            .Where(kv => kv.Value > 0)
            .OrderByDescending(kv => kv.Value)
            .Select(kv =>
            {
                var lv = DisciplinePresets.InternalizationLevel(kv.Value);
                var pct = InternalizationPercent(kv.Value);
                var stateBadge = activeTitles.Contains(kv.Key) ? "在树中" : "曾剪枝 · 内化保留";
                return new InternRow(kv.Key, $"Lv.{lv}", stateBadge, $"累计 {kv.Value} 天", pct);
            })
            .ToList();

        InternalizationList.ItemsSource = internItems;
        EmptyInternHint.Visibility = internItems.Count == 0 ? Visibility.Visible : Visibility.Collapsed;

        // 3. CTDP 日志
        var ctdpLogItems = ctdp.Logs
            .OrderByDescending(l => l.Timestamp)
            .Take(60)
            .Select(l =>
            {
                var (label, hex) = MapCtdpEvent(l.EventType);
                return new CtdpLogRow(
                    label,
                    MakeBrush($"#24{hex}"),
                    MakeBrush($"#{hex}"),
                    string.IsNullOrWhiteSpace(l.ChainName) ? "任务链" : l.ChainName,
                    l.Detail,
                    FormatTime(l.Timestamp));
            })
            .ToList();

        CtdpLogsList.ItemsSource = ctdpLogItems;
        EmptyCtdpLogsHint.Visibility = ctdpLogItems.Count == 0 ? Visibility.Visible : Visibility.Collapsed;

        // 4. RSIP 剪枝日志
        var rsipLogItems = rsip.CollapseLogs
            .OrderByDescending(l => l.Timestamp)
            .Take(60)
            .Select(l =>
            {
                var hex = l.AbsorbedByFaultTolerance ? "E68A00" : "D64550";
                var impact = l.AbsorbedByFaultTolerance
                    ? "容错豁免"
                    : $"连坐移除 {Math.Max(1, l.RemovedTitles.Count)} 项";
                var affected = l.RemovedTitles.Count > 1
                    ? $"影响分支：{string.Join(" → ", l.RemovedTitles)}"
                    : string.Empty;
                return new RsipLogRow(
                    string.IsNullOrWhiteSpace(l.TriggerNodeTitle) ? "国策节点" : l.TriggerNodeTitle,
                    impact,
                    MakeBrush($"#24{hex}"),
                    MakeBrush($"#{hex}"),
                    string.IsNullOrWhiteSpace(l.Reason) ? "备注：无" : $"复盘备注：{l.Reason}",
                    affected,
                    !string.IsNullOrWhiteSpace(affected),
                    FormatTime(l.Timestamp));
            })
            .ToList();

        RsipLogsList.ItemsSource = rsipLogItems;
        EmptyRsipLogsHint.Visibility = rsipLogItems.Count == 0 ? Visibility.Visible : Visibility.Collapsed;
    }

    private void Tab_Checked(object sender, RoutedEventArgs e)
    {
        if (PanelOverview is null || sender is not FrameworkElement { Tag: string tag })
        {
            return;
        }

        PanelOverview.Visibility = tag == "overview" ? Visibility.Visible : Visibility.Collapsed;
        PanelCtdpLogs.Visibility = tag == "ctdp" ? Visibility.Visible : Visibility.Collapsed;
        PanelRsipLogs.Visibility = tag == "rsip" ? Visibility.Visible : Visibility.Collapsed;
    }

    private void Header_MouseDown(object sender, MouseButtonEventArgs e)
    {
        if (e.LeftButton == MouseButtonState.Pressed)
        {
            DragMove();
        }
    }

    private void Close_Click(object sender, RoutedEventArgs e) => Close();

    private static (string Label, string Hex) MapCtdpEvent(string eventType) => eventType switch
    {
        "complete" => ("完成", "2E9E6E"),
        "booking_convert" => ("预约落座", "4F8CFF"),
        "probe_promote" => ("试探转正", "2E9E6E"),
        "probe_exit" => ("结束试探", "8E9099"),
        "break" => ("断链归零", "D64550"),
        "heir_inherit" => ("储君继位", "E68A00"),
        "precedent" => ("写入判例", "4F8CFF"),
        "cancel" => ("手动中止", "8E9099"),
        _ => ("记录", "4F8CFF"),
    };

    private static double InternalizationPercent(int days)
    {
        int[] thresholds = [0, 3, 10, 21, 35, 60];
        for (var i = 0; i < thresholds.Length - 1; i++)
        {
            if (days < thresholds[i + 1])
            {
                return Math.Clamp((double)(days - thresholds[i]) / (thresholds[i + 1] - thresholds[i]) * 100.0, 5, 100);
            }
        }
        return 100;
    }

    private static string FormatTime(long ms)
    {
        if (ms <= 0) return "—";
        try
        {
            return DateTimeOffset.FromUnixTimeMilliseconds(ms).ToLocalTime().ToString("MM-dd HH:mm");
        }
        catch
        {
            return "—";
        }
    }

    private static MediaBrush MakeBrush(string hex) =>
        new SolidColorBrush((MediaColor)MediaColorConverter.ConvertFromString(hex));

    private sealed record ChainRecordRow(string Name, string RoleLabel, string ScoreText, double RatioPercent, string SubText);
    private sealed record InternRow(string Title, string LevelBadge, string StateBadge, string DaysText, double ProgressPercent);
    private sealed record CtdpLogRow(string EventLabel, MediaBrush BadgeBg, MediaBrush BadgeFg, string ChainName, string Detail, string TimeText);
    private sealed record RsipLogRow(string TriggerTitle, string ImpactLabel, MediaBrush BadgeBg, MediaBrush BadgeFg, string ReasonText, string AffectedText, bool HasAffected, string TimeText);
}
