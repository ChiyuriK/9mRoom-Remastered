using System.Windows;
using UserControl = System.Windows.Controls.UserControl;

namespace NineMRoom.Client.App;

public partial class JoinRoomView : UserControl
{
    public JoinRoomView()
    {
        InitializeComponent();
        System.Windows.DataObject.AddPastingHandler(JoinRoomCodeBox, JoinRoomCodeBox_Pasting);
    }

    private void JoinRoomCodeBox_Pasting(object sender, System.Windows.DataObjectPastingEventArgs e)
    {
        if (ViewModel is null || !e.DataObject.GetDataPresent(System.Windows.DataFormats.UnicodeText))
        {
            return;
        }

        var raw = e.DataObject.GetData(System.Windows.DataFormats.UnicodeText) as string;
        if (string.IsNullOrWhiteSpace(raw))
        {
            return;
        }

        var (_, room) = MainViewModel.ParseInviteOrJoinText(raw);
        if (!string.IsNullOrWhiteSpace(room))
        {
            e.CancelCommand();
            ViewModel.JoinRoomCode = room;
            ViewModel.ShowNoticeText($"已识别房间码：{room}");
        }
    }

    private MainViewModel? ViewModel => DataContext as MainViewModel;

    private void RecentRoom_Click(object sender, RoutedEventArgs e)
    {
        if (ViewModel is null || sender is not FrameworkElement el)
        {
            return;
        }

        if (el.Tag is MainViewModel.RecentRoomEntry entry && !string.IsNullOrWhiteSpace(entry.Code))
        {
            ViewModel.JoinRoomCode = entry.Code;
        }
        else if (el.Tag is string code && !string.IsNullOrWhiteSpace(code))
        {
            ViewModel.JoinRoomCode = code;
        }
    }

    private void RecentRoom_RightClick(object sender, System.Windows.Input.MouseButtonEventArgs e)
    {
        if (ViewModel is null || sender is not FrameworkElement { Tag: MainViewModel.RecentRoomEntry entry })
        {
            return;
        }

        ViewModel.RemoveRecentRoom(entry.Code, entry.Server);
        e.Handled = true;
    }

    private void Cancel_Click(object sender, RoutedEventArgs e) => ViewModel?.CloseJoinDialog();

    private async void Join_Click(object sender, RoutedEventArgs e)
    {
        if (ViewModel is not null)
        {
            await ViewModel.ConfirmJoinAsync();
        }
    }

    private async void CreateFriendRoom_Click(object sender, RoutedEventArgs e)
    {
        if (ViewModel is null)
        {
            return;
        }

        var code = await ViewModel.CreateAndJoinFriendRoomAsync(QuickFriendRoomNameBox.Text);
        if (!string.IsNullOrWhiteSpace(code))
        {
            QuickFriendRoomNameBox.Text = string.Empty;
            ViewModel.CloseJoinDialog();
            try { System.Windows.Clipboard.SetText(ViewModel.BuildInviteText()); } catch { }
        }
    }

    private void PasteInvite_Click(object sender, RoutedEventArgs e)
    {
        if (ViewModel is null)
        {
            return;
        }

        try
        {
            var clip = System.Windows.Clipboard.GetText();
            var (_, room) = MainViewModel.ParseInviteOrJoinText(clip);
            if (!string.IsNullOrWhiteSpace(room))
            {
                ViewModel.JoinRoomCode = room;
                ViewModel.ShowNoticeText($"已识别房间码：{room}");
            }
            else if (!string.IsNullOrWhiteSpace(clip) && clip.Trim().Length <= 32)
            {
                ViewModel.JoinRoomCode = clip.Trim();
            }
            else
            {
                ViewModel.ShowNoticeText("剪贴板中未找到有效房间码或邀请链接");
            }
        }
        catch
        {
            // 剪贴板占用时忽略
        }
    }
}
