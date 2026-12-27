using System.Runtime.InteropServices;
using System.Windows;
using System.Windows.Input;
using System.Windows.Interop;
using System.Windows.Threading;
using Media = System.Windows.Media;

namespace NineMRoom.Client.App;

public partial class OverlayWindow : Window
{
    private const int GwlExStyle = -20;
    private const int WsExTransparent = 0x00000020;
    private const int WsExToolWindow = 0x00000080;
    private const int WsExNoActivate = 0x08000000;
    private const double EdgeTrigger = 5;
    private const double DockedWidth = 48;
    private const double EdgeMargin = 12;

    private readonly AppSettings _settings;
    private bool _clickThrough;
    private bool _docked;
    private bool _dockLeft;
    private bool _dockBottomAnchored;
    private double _dockedTop;
    private double _dockedBottom;
    private double _anchorBottom;
    private bool _anchorReady;
    private double _themeWidth = 420;
    private Thickness _themePadding = new(14, 10, 14, 10);
    private DateTimeOffset _ignoreDockUntil = DateTimeOffset.MinValue;
    private string _position = "bottomRight";

    public OverlayWindow(MainViewModel viewModel, AppSettings settings)
    {
        _settings = settings;
        InitializeComponent();
        DataContext = viewModel;

        _clickThrough = settings.OverlayClickThrough;
        WindowStartupLocation = WindowStartupLocation.Manual;

        if (settings.OverlayLeft is double left && settings.OverlayTop is double top)
        {
            Left = left;
            Top = top;
        }
        else
        {
            var area = MonitorWorkArea.Get(this);
            Left = Math.Max(area.Left + 16, area.Right - 400);
            Top = Math.Max(area.Top + 16, area.Bottom - 140);
        }

        SourceInitialized += (_, _) => ApplyExtendedStyles();
        PreviewMouseLeftButtonDown += OnMouseLeftButtonDown;
        Loaded += OnOverlayLoaded;
        SizeChanged += OnOverlaySizeChanged;

        ApplyTheme(
            viewModel.GetEffectiveTheme(),
            reposition: settings.OverlayLeft is null || (settings.OverlayTop is null && settings.OverlayBottom is null));
    }

    private void OnOverlayLoaded(object sender, RoutedEventArgs e)
    {
        var area = MonitorWorkArea.Get(this);
        if (_settings.OverlayBottom is double savedBottom && ActualHeight > 0)
        {
            _anchorBottom = Math.Clamp(savedBottom, area.Top + EdgeMargin + ActualHeight, area.Bottom - EdgeMargin);
            Top = _anchorBottom - ActualHeight;
        }
        else if (ActualHeight > 0)
        {
            _anchorBottom = Math.Min(Top + ActualHeight, area.Bottom - EdgeMargin);
            Top = _anchorBottom - ActualHeight;
        }

        _anchorReady = true;
        ClampToWorkArea();
    }

    private void OnOverlaySizeChanged(object sender, SizeChangedEventArgs e)
    {
        if (_docked || !_anchorReady || ActualWidth <= 0 || ActualHeight <= 0)
        {
            return;
        }

        if (e.HeightChanged && e.NewSize.Height > 0)
        {
            // 固定下界向上延展，防止新成员加入或状态换行时被任务栏遮挡
            var area = MonitorWorkArea.Get(this);
            var targetBottom = _anchorBottom > 0
                ? Math.Min(_anchorBottom, area.Bottom - EdgeMargin)
                : Math.Min(Top + e.PreviousSize.Height, area.Bottom - EdgeMargin);
            Top = Math.Clamp(
                targetBottom - e.NewSize.Height,
                area.Top + EdgeMargin,
                Math.Max(area.Top + EdgeMargin, area.Bottom - e.NewSize.Height - EdgeMargin));
        }

        ClampToWorkArea();
    }

    public void ApplyTheme(OverlayTheme theme, bool reposition = true)
    {
        if (_docked)
        {
            ExpandFromDock();
        }

        Resources["OverlayTextBrush"] = new Media.SolidColorBrush(ParseColor(theme.Text, Media.Colors.White));
        Resources["OverlayMutedBrush"] = new Media.SolidColorBrush(ParseColor(theme.Muted, Media.Colors.LightGray));
        Resources["OverlayFontSize"] = theme.FontSize;
        Resources["OverlayNameWeight"] = ParseWeight(theme.FontWeight);
        Resources["OverlayFontFamily"] = new Media.FontFamily(
            string.IsNullOrWhiteSpace(theme.FontFamily) ? "Segoe UI" : theme.FontFamily);
        Resources["OverlayOneLineWrap"] = theme.WrapInOneLine
            ? System.Windows.TextWrapping.Wrap
            : System.Windows.TextWrapping.NoWrap;

        _themeWidth = theme.Width;
        _themePadding = new Thickness(theme.Padding);
        RootBorder.Background = new Media.SolidColorBrush(ParseColor(theme.Background, Media.Colors.Transparent));
        RootBorder.BorderBrush = new Media.SolidColorBrush(ParseColor(theme.Border, Media.Colors.Transparent));
        RootBorder.BorderThickness = new Thickness(theme.BorderThickness);
        RootBorder.CornerRadius = new CornerRadius(theme.CornerRadius);
        RootBorder.Padding = _themePadding;

        HeaderText.Visibility = theme.ShowHeader ? Visibility.Visible : Visibility.Collapsed;
        MembersList.ItemTemplate = (DataTemplate)FindResource(
            theme.Layout == "oneLine" ? "OneLineTemplate" : "TwoLineTemplate");
        Width = _themeWidth;

        _position = theme.Position == "bottomCenter" ? "bottomCenter" : "bottomRight";

        if (!reposition)
        {
            return;
        }

        Dispatcher.BeginInvoke(new Action(() =>
        {
            PositionByTheme();
            SavePosition();
        }), DispatcherPriority.Loaded);
    }

    private void PositionByTheme()
    {
        var area = MonitorWorkArea.Get(this);
        var width = ActualWidth > 0 ? ActualWidth : Width;
        var height = ActualHeight > 0 ? ActualHeight : 120;

        if (_position == "bottomCenter")
        {
            Left = area.Left + (area.Width - width) / 2;
            Top = area.Bottom - height - 24;
            _anchorBottom = area.Bottom - 24;
        }
        else
        {
            Left = area.Right - width - 12;
            Top = area.Bottom - height - 12;
            _anchorBottom = area.Bottom - 12;
        }
        _anchorReady = true;
    }

    private void SavePosition()
    {
        _settings.OverlayLeft = Left;
        _settings.OverlayTop = Top;
        if (ActualHeight > 0)
        {
            _anchorBottom = Top + ActualHeight;
            _settings.OverlayBottom = _anchorBottom;
        }
        SettingsStore.Save(_settings, notify: false);
    }

    public void ResetPosition()
    {
        if (_docked)
        {
            ExpandFromDock(save: false);
        }

        PositionByTheme();
        SavePosition();
    }

    private void DockToSide(bool left, bool anchorBottom = false)
    {
        if (_docked)
        {
            return;
        }

        var area = MonitorWorkArea.Get(this);
        var currentHeight = ActualHeight > 0 ? ActualHeight : 120;
        _docked = true;
        _dockLeft = left;
        _dockBottomAnchored = anchorBottom;
        _dockedTop = Top > 0 ? Top : area.Top + 80;
        _dockedBottom = anchorBottom ? area.Bottom - EdgeMargin : Top + currentHeight;
        MainPanel.Visibility = Visibility.Collapsed;
        DockedPanel.Visibility = Visibility.Visible;
        RootBorder.Padding = new Thickness(6);
        Width = DockedWidth;

        Dispatcher.BeginInvoke(new Action(() =>
        {
            var curArea = MonitorWorkArea.Get(this);
            Left = left ? curArea.Left : curArea.Right - ActualWidth;
            Top = anchorBottom
                ? Math.Max(curArea.Top + EdgeMargin, curArea.Bottom - ActualHeight - EdgeMargin)
                : Math.Clamp(_dockedTop, curArea.Top + EdgeMargin,
                    Math.Max(curArea.Top + EdgeMargin, curArea.Bottom - ActualHeight - EdgeMargin));
        }), DispatcherPriority.Loaded);
    }

    private void ExpandFromDock(bool save = true)
    {
        if (!_docked)
        {
            return;
        }

        var wasLeft = _dockLeft;
        var wasBottom = _dockBottomAnchored;
        _docked = false;
        _dockBottomAnchored = false;
        DockedPanel.Visibility = Visibility.Collapsed;
        MainPanel.Visibility = Visibility.Visible;
        RootBorder.Padding = _themePadding;
        Width = _themeWidth;

        UpdateLayout();
        var area = MonitorWorkArea.Get(this);
        Left = wasLeft
            ? area.Left + EdgeMargin
            : area.Right - ActualWidth - EdgeMargin;
        var targetTop = wasBottom
            ? _dockedBottom - ActualHeight
            : _dockedTop;
        Top = Math.Clamp(targetTop, area.Top + EdgeMargin,
            Math.Max(area.Top + EdgeMargin, area.Bottom - ActualHeight - EdgeMargin));
        _anchorBottom = Top + ActualHeight;
        _anchorReady = true;

        if (save)
        {
            SavePosition();
        }
    }

    private void ClampToWorkArea()
    {
        if (_docked || ActualWidth <= 0 || ActualHeight <= 0)
        {
            return;
        }

        var area = MonitorWorkArea.Get(this);
        const double margin = 12;

        if (Left + ActualWidth > area.Right - margin)
        {
            Left = area.Right - ActualWidth - margin;
        }

        if (Top + ActualHeight > area.Bottom - margin)
        {
            Top = area.Bottom - ActualHeight - margin;
        }

        if (Left < area.Left + margin)
        {
            Left = area.Left + margin;
        }

        if (Top < area.Top + margin)
        {
            Top = area.Top + margin;
        }
    }

    public bool ClickThrough
    {
        get => _clickThrough;
        set
        {
            if (_clickThrough == value)
            {
                return;
            }

            _clickThrough = value;
            ApplyExtendedStyles();
        }
    }

    private void ApplyExtendedStyles()
    {
        var handle = new WindowInteropHelper(this).Handle;
        if (handle == IntPtr.Zero)
        {
            return;
        }

        var style = GetWindowLong(handle, GwlExStyle);
        style |= WsExToolWindow | WsExNoActivate;

        if (_clickThrough)
        {
            style |= WsExTransparent;
        }
        else
        {
            style &= ~WsExTransparent;
        }

        SetWindowLong(handle, GwlExStyle, style);
    }

    private void OnMouseLeftButtonDown(object sender, MouseButtonEventArgs e)
    {
        if (_clickThrough || e.ChangedButton != MouseButton.Left)
        {
            return;
        }

        if (IsScrollBarSource(e.OriginalSource))
        {
            return;
        }

        if (_docked)
        {
            if (e.ClickCount >= 2)
            {
                ExpandFromDock();
                _ignoreDockUntil = DateTimeOffset.UtcNow.AddMilliseconds(500);
                e.Handled = true;
                return;
            }

            var oldLeft = Left;
            var oldTop = Top;
            try
            {
                DragMove();
            }
            catch
            {
                return;
            }

            if (Math.Abs(Left - oldLeft) < 4 && Math.Abs(Top - oldTop) < 4)
            {
                ExpandFromDock();
                _ignoreDockUntil = DateTimeOffset.UtcNow.AddMilliseconds(500);
            }
            else
            {
                var area = MonitorWorkArea.Get(this);
                if (Left <= area.Left + EdgeMargin)
                {
                    Left = area.Left;
                }
                else if (Left + ActualWidth >= area.Right - EdgeMargin)
                {
                    Left = area.Right - ActualWidth;
                }

                _dockLeft = Left + ActualWidth / 2 < area.Left + area.Width / 2;
                _dockedTop = Top;
            }

            e.Handled = true;
            return;
        }

        if (e.ClickCount >= 2)
        {
            if (DateTimeOffset.UtcNow >= _ignoreDockUntil)
            {
                DockToSide(left: false, anchorBottom: true);
            }

            e.Handled = true;
            return;
        }

        try
        {
            DragMove();
        }
        catch
        {
            // 窗口句柄异常时忽略拖动
            return;
        }

        var monitor = MonitorWorkArea.Get(this);
        var centerX = Left + ActualWidth / 2;
        if (centerX <= monitor.Left + EdgeTrigger)
        {
            DockToSide(left: true);
        }
        else if (centerX >= monitor.Right - EdgeTrigger)
        {
            DockToSide(left: false);
        }
        else
        {
            ClampToWorkArea();
            SavePosition();
        }

        e.Handled = true;
    }

    private void DockToNearestSide()
    {
        var area = MonitorWorkArea.Get(this);
        DockToSide(left: Left + ActualWidth / 2 < area.Left + area.Width / 2);
    }

    private static bool IsScrollBarSource(object source)
    {
        var current = source as DependencyObject;
        while (current is not null && current is not Window)
        {
            if (current is System.Windows.Controls.Primitives.ScrollBar)
            {
                return true;
            }

            current = Media.VisualTreeHelper.GetParent(current);
        }

        return false;
    }

    private static Media.Color ParseColor(string value, Media.Color fallback)
    {
        try
        {
            return (Media.Color)Media.ColorConverter.ConvertFromString(value);
        }
        catch
        {
            return fallback;
        }
    }

    private static FontWeight ParseWeight(string value) => value switch
    {
        "Normal" => FontWeights.Normal,
        "Medium" => FontWeights.Medium,
        "Bold" => FontWeights.Bold,
        _ => FontWeights.SemiBold
    };

    [DllImport("user32.dll")]
    private static extern int GetWindowLong(IntPtr hWnd, int index);

    [DllImport("user32.dll")]
    private static extern int SetWindowLong(IntPtr hWnd, int index, int newStyle);
}
