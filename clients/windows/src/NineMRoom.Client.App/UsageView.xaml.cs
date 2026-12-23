using System.Windows;
using System.Windows.Controls;
using NineMRoom.Client.App.Controls;

namespace NineMRoom.Client.App;

public partial class UsageView : System.Windows.Controls.UserControl
{
    public UsageView()
    {
        InitializeComponent();
    }

    private UsageViewModel? ViewModel => DataContext as UsageViewModel;

    public event Action? OpenAppRulesRequested;

    private void OpenAppRules_Click(object sender, RoutedEventArgs e) => OpenAppRulesRequested?.Invoke();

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
