using System.Windows;
using System.Windows.Controls;
using System.Windows.Input;
using NineMRoom.Client.App.Controls;

namespace NineMRoom.Client.App;

public partial class UsageView : System.Windows.Controls.UserControl
{
    private static readonly (string Id, string Label)[] QuickCategories =
    [
        ("coding", "编程"),
        ("writing", "写作"),
        ("reading", "阅读"),
        ("meeting", "会议"),
        ("browsing", "浏览"),
        ("social", "社交"),
        ("media", "影音"),
        ("game", "游戏"),
        ("life", "生活"),
        ("other", "其他")
    ];

    public UsageView()
    {
        InitializeComponent();
    }

    private UsageViewModel? ViewModel => DataContext as UsageViewModel;

    public event Action? OpenAppRulesRequested;

    private void OpenAppRules_Click(object sender, RoutedEventArgs e) => OpenAppRulesRequested?.Invoke();

    private void AppCategoryPill_Click(object sender, MouseButtonEventArgs e)
    {
        if (ViewModel is null || sender is not FrameworkElement { Tag: UsageAppBarItem item } anchor)
        {
            return;
        }

        var menu = new ContextMenu();
        foreach (var (id, label) in QuickCategories)
        {
            var mi = new MenuItem
            {
                Header = string.Equals(id, item.CategoryId, StringComparison.OrdinalIgnoreCase)
                    ? $"✓ {label}"
                    : label
            };
            mi.Click += (_, _) => ViewModel.QuickSetAppCategory(item.AppId, item.Name, id);
            menu.Items.Add(mi);
        }

        menu.PlacementTarget = anchor;
        menu.IsOpen = true;
        e.Handled = true;
    }

    private void Refresh_Click(object sender, RoutedEventArgs e)
    {
        ViewModel?.Refresh();
    }

    private async void SyncNow_Click(object sender, RoutedEventArgs e)
    {
        if (ViewModel is not null)
        {
            await ViewModel.SyncNowAsync(silent: false);
        }
    }

    private void Range_Checked(object sender, RoutedEventArgs e)
    {
        if (sender is M3SegmentedButton button && button.Tag is string range && ViewModel is not null)
        {
            ViewModel.SelectedRange = range;
        }
    }

    private async void GenerateKey_Click(object sender, RoutedEventArgs e)
    {
        if (ViewModel is null)
        {
            return;
        }

        var key = await ViewModel.GenerateSyncKeyAsync();
        if (!string.IsNullOrEmpty(key))
        {
            TryCopy(key);
        }
    }

    private async void BindKey_Click(object sender, RoutedEventArgs e)
    {
        if (ViewModel is not null)
        {
            await ViewModel.BindSyncKeyAsync();
        }
    }

    private void CopyKey_Click(object sender, RoutedEventArgs e)
    {
        var key = ViewModel?.SyncKeyInput?.Trim();
        if (!string.IsNullOrEmpty(key))
        {
            TryCopy(key);
        }
    }

    private void UnbindKey_Click(object sender, RoutedEventArgs e)
    {
        ViewModel?.UnbindSyncKey();
    }

    private static void TryCopy(string text)
    {
        try
        {
            System.Windows.Clipboard.SetText(text);
        }
        catch
        {
            // 剪贴板占用时静默忽略
        }
    }
}
