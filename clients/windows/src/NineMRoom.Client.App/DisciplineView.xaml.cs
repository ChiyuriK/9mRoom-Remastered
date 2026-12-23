using System.Windows;
using System.Windows.Controls;
using NineMRoom.Client.Core;
using UserControl = System.Windows.Controls.UserControl;

namespace NineMRoom.Client.App;

public partial class DisciplineView : UserControl
{
    public DisciplineView()
    {
        InitializeComponent();
        IsVisibleChanged += (_, _) =>
        {
            if (IsVisible)
            {
                Vm?.EnsureFirstRunGuideShown();
            }
        };
    }

    private DisciplineViewModel? Vm => DataContext as DisciplineViewModel;

    private void GuideNext_Click(object sender, RoutedEventArgs e) => Vm?.NextGuidePage();
    private void GuideClose_Click(object sender, RoutedEventArgs e) => Vm?.CloseFirstRunGuide();

    private void WizardRitual_Click(object sender, RoutedEventArgs e)
    {
        if (sender is FrameworkElement { Tag: string ritual })
        {
            WizardRitualBox.Text = ritual;
        }
    }

    private void WizardCustomRitual_Click(object sender, RoutedEventArgs e)
    {
        WizardRitualBox.Focus();
        WizardRitualBox.SelectAll();
    }

    private void WizardDuration_Click(object sender, RoutedEventArgs e)
    {
        if (sender is FrameworkElement { Tag: string mins })
        {
            WizardDurationBox.Text = mins;
        }
    }

    private void WizardCustomDuration_Click(object sender, RoutedEventArgs e)
    {
        WizardDurationBox.Focus();
        WizardDurationBox.SelectAll();
    }

    private void WizardCreateChain_Click(object sender, RoutedEventArgs e)
    {
        var ritual = WizardRitualBox.Text;
        var mins = int.TryParse(WizardDurationBox.Text?.Trim(), out var parsed) ? parsed : 45;
        Vm?.CreateChainFromWizard(ritual, mins);
    }

    private void Section_Checked(object sender, RoutedEventArgs e)
    {
        if (Vm is null || sender is not FrameworkElement { Tag: string section })
        {
            return;
        }

        Vm.SelectedSection = section;
    }

    private async void SyncNow_Click(object sender, RoutedEventArgs e)
    {
        if (Vm is not null)
        {
            await Vm.SyncNowAsync(silent: false);
        }
    }

    // ==================== CTDP ====================
    private void CompleteActive_Click(object sender, RoutedEventArgs e) => Vm?.CompleteActiveUnit();
    private void PromoteProbe_Click(object sender, RoutedEventArgs e) => Vm?.PromoteProbe();
    private void ExitProbe_Click(object sender, RoutedEventArgs e) => Vm?.ExitProbeGuiltFree();
    private void ManualVerdict_Click(object sender, RoutedEventArgs e) => Vm?.OpenManualVerdict();
    private void CancelActive_Click(object sender, RoutedEventArgs e) => Vm?.CancelActiveSession();

    private void VerdictAllow_Click(object sender, RoutedEventArgs e) => Vm?.CommitVerdictAllowPrecedent();
    private void VerdictBreak_Click(object sender, RoutedEventArgs e) => Vm?.CommitVerdictBreakChain();
    private void VerdictDismiss_Click(object sender, RoutedEventArgs e) => Vm?.DismissVerdict();

    private void NewChain_Click(object sender, RoutedEventArgs e) => Vm?.BeginCreateChain();

    private void ApplyCtdpPreset_Click(object sender, RoutedEventArgs e)
    {
        if (sender is FrameworkElement { Tag: CtdpChainPreset preset })
        {
            Vm?.BeginCreateChain(preset);
        }
    }

    private void SaveChain_Click(object sender, RoutedEventArgs e) => Vm?.SaveEditingChain();

    private void CancelChainEdit_Click(object sender, RoutedEventArgs e)
    {
        if (Vm is not null)
        {
            Vm.IsChainEditorOpen = false;
        }
    }

    private void StartFocus_Click(object sender, RoutedEventArgs e)
    {
        if (sender is FrameworkElement { Tag: string id })
        {
            Vm?.StartFocus(id, isProbe: false);
        }
    }

    private void StartBooking_Click(object sender, RoutedEventArgs e)
    {
        if (sender is FrameworkElement { Tag: string id })
        {
            Vm?.StartBooking(id);
        }
    }

    private void StartProbe_Click(object sender, RoutedEventArgs e)
    {
        if (sender is FrameworkElement { Tag: string id })
        {
            Vm?.StartFocus(id, isProbe: true);
        }
    }

    private void ChainVerdict_Click(object sender, RoutedEventArgs e)
    {
        if (sender is FrameworkElement { Tag: string id })
        {
            Vm?.OpenManualVerdict(id);
        }
    }

    private void EditChain_Click(object sender, RoutedEventArgs e)
    {
        if (sender is FrameworkElement { Tag: string id })
        {
            Vm?.BeginEditChain(id);
        }
    }

    private void DeleteChain_Click(object sender, RoutedEventArgs e)
    {
        if (sender is FrameworkElement { Tag: string id })
        {
            Vm?.DeleteChain(id);
        }
    }

    private void RemovePrecedent_Click(object sender, RoutedEventArgs e)
    {
        if (sender is FrameworkElement { Tag: CtdpPrecedentDisplayItem item })
        {
            Vm?.RemovePrecedent(item.ChainId, item.PrecedentId);
        }
    }

    // ==================== RSIP ====================
    private void SettleToday_Click(object sender, RoutedEventArgs e) => Vm?.SettleToday();
    private void NewNode_Click(object sender, RoutedEventArgs e) => Vm?.BeginCreateNode();

    private void ApplyRsipPreset_Click(object sender, RoutedEventArgs e)
    {
        if (sender is FrameworkElement { Tag: RsipNodePreset preset })
        {
            Vm?.BeginCreateNode(null, preset);
        }
    }

    private void PickColorSwatch_Click(object sender, RoutedEventArgs e)
    {
        if (Vm is not null && sender is FrameworkElement { Tag: string hex })
        {
            Vm.EditNodeColor = hex;
        }
    }

    private void SaveNode_Click(object sender, RoutedEventArgs e) => Vm?.SaveEditingNode();

    private void CancelNodeEdit_Click(object sender, RoutedEventArgs e)
    {
        if (Vm is not null)
        {
            Vm.IsNodeEditorOpen = false;
        }
    }

    private void AddChildNode_Click(object sender, RoutedEventArgs e)
    {
        if (sender is FrameworkElement { Tag: string id })
        {
            Vm?.BeginCreateNode(id);
        }
    }

    private void EditNode_Click(object sender, RoutedEventArgs e)
    {
        if (sender is FrameworkElement { Tag: string id })
        {
            Vm?.BeginEditNode(id);
        }
    }

    private void PruneNode_Click(object sender, RoutedEventArgs e)
    {
        if (sender is FrameworkElement { Tag: string id })
        {
            Vm?.RequestPrunePreview(id);
        }
    }

    private void AlertPrune_Click(object sender, RoutedEventArgs e)
    {
        if (sender is FrameworkElement { Tag: RsipAlertDisplayItem alert })
        {
            Vm?.RequestPrunePreview(alert.NodeId, alert.Reason);
        }
    }

    private void AlertDismiss_Click(object sender, RoutedEventArgs e)
    {
        if (sender is FrameworkElement { Tag: RsipAlertDisplayItem alert })
        {
            Vm?.DismissAlert(alert.NodeId, alert.Date);
        }
    }

    private void ConfirmPrune_Click(object sender, RoutedEventArgs e) => Vm?.ConfirmPrune();
    private void CancelPrune_Click(object sender, RoutedEventArgs e) => Vm?.CancelPrune();

    private void RsipViewMode_Checked(object sender, RoutedEventArgs e)
    {
        if (Vm is not null && sender is FrameworkElement { Tag: string mode })
        {
            Vm.RsipViewMode = mode;
        }
    }

    private void TreeZoomIn_Click(object sender, RoutedEventArgs e) => Vm?.ZoomInTree();
    private void TreeZoomOut_Click(object sender, RoutedEventArgs e) => Vm?.ZoomOutTree();
    private void TreeZoomReset_Click(object sender, RoutedEventArgs e) => Vm?.ResetTreeZoom();

    private void GraphNode_Click(object sender, System.Windows.Input.MouseButtonEventArgs e)
    {
        if (sender is FrameworkElement { Tag: string id })
        {
            Vm?.SelectRsipNode(id);
        }
    }

    private void OpenHistory_Click(object sender, RoutedEventArgs e)
    {
        if (Vm is null)
        {
            return;
        }

        var window = new DisciplineHistoryWindow(Vm.GetCtdpSnapshot(), Vm.GetRsipSnapshot())
        {
            Owner = Window.GetWindow(this)
        };
        window.ShowDialog();
    }

    private void OpenGuide_Click(object sender, RoutedEventArgs e)
    {
        var window = new DisciplineGuideWindow
        {
            Owner = Window.GetWindow(this)
        };
        window.ShowDialog();
    }

    // ==================== Settings ====================
    private void SaveTemplates_Click(object sender, RoutedEventArgs e) => Vm?.SaveTemplatePreferences();
}
