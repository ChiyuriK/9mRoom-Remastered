using System.Diagnostics;
using System.Windows;
using System.Windows.Input;
using System.Windows.Media;
using System.Windows.Threading;
using MaterialDesignThemes.Wpf;
using MediaColor = System.Windows.Media.Color;
using MediaColorConverter = System.Windows.Media.ColorConverter;
using SolidBrush = System.Windows.Media.SolidColorBrush;

namespace NineMRoom.Client.App;

public partial class DisciplineGuideWindow : Window
{
    public const string OriginalArticleUrl = "https://zhuanlan.zhihu.com/p/1930893902623245386";

    private readonly DispatcherTimer _animTimer;
    private int _tick;

    public DisciplineGuideWindow()
    {
        InitializeComponent();

        _animTimer = new DispatcherTimer { Interval = TimeSpan.FromMilliseconds(90) };
        _animTimer.Tick += (_, _) => StepCtdpAnimation();
        _animTimer.Start();
        Closed += (_, _) => _animTimer.Stop();
    }

    private void TitleBar_MouseLeftButtonDown(object sender, MouseButtonEventArgs e)
    {
        if (e.LeftButton == MouseButtonState.Pressed)
        {
            DragMove();
        }
    }

    private void Close_Click(object sender, RoutedEventArgs e) => Close();

    private void ToggleArticle_Click(object sender, RoutedEventArgs e)
    {
        var open = OfflineArticlePanel.Visibility != Visibility.Visible;
        OfflineArticlePanel.Visibility = open ? Visibility.Visible : Visibility.Collapsed;
        ArticleToggleText.Text = open ? "收起离线精读" : "展开离线精读";
        ArticleToggleIcon.Kind = open ? PackIconKind.ChevronUp : PackIconKind.ChevronDown;
    }

    private void StepCtdpAnimation()
    {
        _tick = (_tick + 1) % 120;
        var pct = (_tick / 119.0) * 100.0;
        CtdpAnimBar.Value = pct;

        var activeBg = Brush("#2A4F8CFF");
        var activeBorder = Brush("#4F8CFF");
        var idleBg = Brush("#148899AA");
        var transparent = System.Windows.Media.Brushes.Transparent;

        if (_tick < 40)
        {
            StepBookBox.Background = activeBg;
            StepBookBox.BorderBrush = activeBorder;
            StepSeatBox.Background = idleBg;
            StepSeatBox.BorderBrush = transparent;
            StepChainBox.Background = idleBg;
            StepChainBox.BorderBrush = transparent;
            StepChainLabel.Text = "#1 → #2 → #3";
            CtdpAnimCaption.Text = "阶段 1：发出预约动作，留出 15 分钟收尾杂事，轻松跨过启动门槛。";
        }
        else if (_tick < 82)
        {
            StepBookBox.Background = idleBg;
            StepBookBox.BorderBrush = transparent;
            StepSeatBox.Background = activeBg;
            StepSeatBox.BorderBrush = activeBorder;
            StepChainBox.Background = idleBg;
            StepChainBox.BorderBrush = transparent;
            StepChainLabel.Text = "专注进行中…";
            CtdpAnimCaption.Text = "阶段 2：落座「神圣座位」，屏幕监考自动护航，积累本节工作量证明。";
        }
        else
        {
            StepBookBox.Background = idleBg;
            StepBookBox.BorderBrush = transparent;
            StepSeatBox.Background = idleBg;
            StepSeatBox.BorderBrush = transparent;
            StepChainBox.Background = Brush("#2A2E9E6E");
            StepChainBox.BorderBrush = Brush("#2E9E6E");
            StepChainLabel.Text = _tick > 105 ? "晋升 ## (3/3)" : "#1 → #2 → #3";
            CtdpAnimCaption.Text = "阶段 3：完成本节！每 3 个一级节点自动晋升为二级勋章 ##，越长越舍不得中断。";
        }
    }

    private void DemoAllowPrecedent_Click(object sender, RoutedEventArgs e)
    {
        VerdictStageCard.Background = Brush("#1C2E9E6E");
        VerdictStageCard.BorderBrush = Brush("#2E9E6E");
        VerdictIconBg.Background = Brush("#282E9E6E");
        VerdictIcon.Kind = PackIconKind.Check;
        VerdictIcon.Foreground = Brush("#2E9E6E");
        VerdictBadge.Background = Brush("#332E9E6E");
        VerdictBadgeText.Text = "已立判例";
        VerdictDemoStatus.Text = "已写为例外判例：在本条任务链未断裂前，切去该应用永久放行";
        VerdictDemoDetail.Text = "主链保留：#12  |  判例法典：1 条（不再反复纠结，但也彻底失去了「就这一次」的借口）";
    }

    private void DemoBreakChain_Click(object sender, RoutedEventArgs e)
    {
        VerdictStageCard.Background = Brush("#22D64550");
        VerdictStageCard.BorderBrush = Brush("#D64550");
        VerdictIconBg.Background = Brush("#28D64550");
        VerdictIcon.Kind = PackIconKind.Close;
        VerdictIcon.Foreground = Brush("#D64550");
        VerdictBadge.Background = Brush("#33D64550");
        VerdictBadgeText.Text = "已断链";
        VerdictDemoStatus.Text = "判定断链：主链从 #12 归零为 #0，判例法典随本轮周期清空";
        VerdictDemoDetail.Text = "主链：#0  |  下一次专注你会更珍惜来之不易的链长，这就是 CTDP 的敬畏感来源。";
    }

    private void DemoHeirInherit_Click(object sender, RoutedEventArgs e)
    {
        VerdictStageCard.Background = Brush("#22E68A00");
        VerdictStageCard.BorderBrush = Brush("#E68A00");
        VerdictIconBg.Background = Brush("#28E68A00");
        VerdictIcon.Kind = PackIconKind.CrownOutline;
        VerdictIcon.Foreground = Brush("#E68A00");
        VerdictBadge.Background = Brush("#33E68A00");
        VerdictBadgeText.Text = "储君继位";
        VerdictDemoStatus.Text = "储君继承生效：轻量储君链（#5）顶替主链继位";
        VerdictDemoDetail.Text = "主链保留：#5（避免归零挫败）  |  储君链：#0（重新培养下一任储君）";
    }

    private void DemoResetVerdict_Click(object sender, RoutedEventArgs e)
    {
        VerdictStageCard.Background = Brush("#18E68A00");
        VerdictStageCard.BorderBrush = Brush("#E68A00");
        VerdictIconBg.Background = Brush("#28E68A00");
        VerdictIcon.Kind = PackIconKind.AlertOutline;
        VerdictIcon.Foreground = Brush("#E68A00");
        VerdictBadge.Background = Brush("#33E68A00");
        VerdictBadgeText.Text = "待裁决";
        VerdictDemoStatus.Text = "专注监考提醒：切入视频应用已满 15 秒";
        VerdictDemoDetail.Text = "主链当前：#12 (###×1 · ##×1)  |  储君链：#5  |  判例法典：0 条";
    }

    private void DemoRsipViolate_Click(object sender, RoutedEventArgs e)
    {
        if (DemoWatertightSwitch.IsChecked == true)
        {
            RsipDemoBoard.Background = Brush("#224F8CFF");
            RsipDemoBoard.BorderBrush = Brush("#4F8CFF");
            RsipDemoCaption.Text = "水密隔舱生效：不可抗力保护已拦截本次剪枝，3 条国策全部完好保留。";
            return;
        }

        DemoNodeMid.Background = Brush("#24D64550");
        DemoNodeMid.BorderBrush = Brush("#D64550");
        DemoNodeMid.Opacity = 0.55;
        DemoNodeLeaf.Background = Brush("#24D64550");
        DemoNodeLeaf.BorderBrush = Brush("#D64550");
        DemoNodeLeaf.Opacity = 0.45;
        DemoEdge2.Foreground = Brush("#D64550");
        RsipDemoBoard.Background = Brush("#14D64550");
        RsipDemoBoard.BorderBrush = Brush("#66D64550");
        RsipDemoCaption.Text = "连坐剪枝生效：「早起运动」及下游「晨间阅读」一并移除；上游「电子宵禁」安全，且历史内化 Lv.2 永久保留。";
    }

    private void DemoWatertight_Changed(object sender, RoutedEventArgs e)
    {
        if (DemoWatertightSwitch.IsChecked == true)
        {
            RsipDemoBoard.Background = Brush("#1E4F8CFF");
            RsipDemoBoard.BorderBrush = Brush("#4F8CFF");
            RsipDemoCaption.Text = "水密隔舱已开启：现在点击「模拟违约」，可以看到护盾如何冻结剪枝结算。";
        }
        else
        {
            DemoRsipReset_Click(sender, e);
        }
    }

    private void DemoRsipReset_Click(object sender, RoutedEventArgs e)
    {
        DemoNodeMid.Background = Brush("#242E9E6E");
        DemoNodeMid.BorderBrush = Brush("#2E9E6E");
        DemoNodeMid.Opacity = 1.0;
        DemoNodeLeaf.Background = Brush("#242E9E6E");
        DemoNodeLeaf.BorderBrush = Brush("#2E9E6E");
        DemoNodeLeaf.Opacity = 1.0;
        DemoEdge2.Foreground = Brush("#2E9E6E");
        RsipDemoBoard.Background = Brush("#142E9E6E");
        RsipDemoBoard.BorderBrush = Brush("#332E9E6E");
        RsipDemoCaption.Text = "当前状态：3 条国策全部存活 · 历史内化 Lv.2（累计 14 天，即使剪枝也不会归零）";
    }

    private void OpenArticle_Click(object sender, RoutedEventArgs e)
    {
        try
        {
            Process.Start(new ProcessStartInfo
            {
                FileName = OriginalArticleUrl,
                UseShellExecute = true
            });
        }
        catch
        {
            // 忽略浏览器启动失败
        }
    }

    private static SolidBrush Brush(string hex)
    {
        var c = (MediaColor)MediaColorConverter.ConvertFromString(hex);
        var b = new SolidBrush(c);
        b.Freeze();
        return b;
    }
}
