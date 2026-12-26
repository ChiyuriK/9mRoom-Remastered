using System.ComponentModel;
using System.Windows;
using System.Windows.Controls;
using System.Windows.Input;
using System.Windows.Media;
using System.Windows.Shapes;
using Point = System.Windows.Point;
using Size = System.Windows.Size;
using TextBox = System.Windows.Controls.TextBox;
using TextCompositionEventArgs = System.Windows.Input.TextCompositionEventArgs;
using UserControl = System.Windows.Controls.UserControl;
using VisualTreeHelper = System.Windows.Media.VisualTreeHelper;

namespace NineMRoom.Client.App;

public partial class FocusView : UserControl
{
    private MainViewModel? _boundVm;
    private ImmersiveFocusWindow? _immersiveWindow;

    public FocusView()
    {
        InitializeComponent();
        DataContextChanged += OnDataContextChanged;
        Loaded += (_, _) =>
        {
            BuildDialTicks();
            UpdateDialArc();
        };
        IsVisibleChanged += (_, _) =>
        {
            if (IsVisible)
            {
                BuildDialTicks();
                UpdateDialArc();
            }
        };
    }

    private void BuildDialTicks()
    {
        if (PartDialTicks is null || PartDialTicks.Children.Count > 0)
        {
            return;
        }

        const double cx = 160;
        const double cy = 160;
        const double rOuter = 154;

        for (var i = 0; i < 60; i++)
        {
            var angle = (i * 6.0 - 90.0) * Math.PI / 180.0;
            var major = i % 5 == 0;
            var rInner = major ? 142.0 : 147.0;
            var line = new Line
            {
                X1 = cx + Math.Cos(angle) * rOuter,
                Y1 = cy + Math.Sin(angle) * rOuter,
                X2 = cx + Math.Cos(angle) * rInner,
                Y2 = cy + Math.Sin(angle) * rInner,
                StrokeThickness = major ? 1.8 : 1.1,
                StrokeStartLineCap = PenLineCap.Round,
                StrokeEndLineCap = PenLineCap.Round,
                Opacity = major ? 0.55 : 0.28
            };
            line.SetResourceReference(Shape.StrokeProperty, "BrushOnSurfaceVariant");
            PartDialTicks.Children.Add(line);
        }
    }

    private void ToggleHistory_Click(object sender, RoutedEventArgs e)
    {
        var open = FocusHistoryPanel.Visibility != Visibility.Visible;
        FocusHistoryPanel.Visibility = open ? Visibility.Visible : Visibility.Collapsed;
        HistoryToggleLabel.Text = open ? "收起近 7 天明细" : "展开近 7 天明细";
        HistoryToggleIcon.Kind = open
            ? MaterialDesignThemes.Wpf.PackIconKind.ChevronUp
            : MaterialDesignThemes.Wpf.PackIconKind.ChevronDown;
    }

    private MainViewModel? ViewModel => DataContext as MainViewModel;

    private void OnDataContextChanged(object sender, DependencyPropertyChangedEventArgs e)
    {
        if (_boundVm is not null)
        {
            _boundVm.PropertyChanged -= ViewModel_PropertyChanged;
        }

        _boundVm = DataContext as MainViewModel;
        if (_boundVm is not null)
        {
            _boundVm.PropertyChanged += ViewModel_PropertyChanged;
        }

        UpdateDialArc();
    }

    private void ViewModel_PropertyChanged(object? sender, PropertyChangedEventArgs e)
    {
        if (e.PropertyName is nameof(MainViewModel.TimerProgressFraction)
            or nameof(MainViewModel.TimerText)
            or nameof(MainViewModel.IsTimerRunning))
        {
            UpdateDialArc();
        }
    }

    private void UpdateDialArc()
    {
        if (PartProgressArc is null || ViewModel is null)
        {
            return;
        }

        var fraction = Math.Clamp(ViewModel.TimerProgressFraction, 0.0, 1.0);
        if (fraction <= 0.001)
        {
            PartProgressArc.Data = null;
            return;
        }

        const double cx = 160;
        const double cy = 160;
        const double r = 125.5;

        if (fraction >= 0.999)
        {
            PartProgressArc.Data = new EllipseGeometry(new Point(cx, cy), r, r);
            return;
        }

        var angleRad = (fraction * 360.0 - 90.0) * Math.PI / 180.0;
        var start = new Point(cx, cy - r);
        var end = new Point(cx + r * Math.Cos(angleRad), cy + r * Math.Sin(angleRad));
        var isLarge = fraction > 0.5;

        var figure = new PathFigure { StartPoint = start, IsClosed = false };
        figure.Segments.Add(new ArcSegment(end, new Size(r, r), 0, isLarge, SweepDirection.Clockwise, true));
        var geo = new PathGeometry();
        geo.Figures.Add(figure);
        PartProgressArc.Data = geo;
    }

    private void TimerToggle_Click(object sender, RoutedEventArgs e) => ViewModel?.ToggleTimer();

    private void TimerReset_Click(object sender, RoutedEventArgs e) => ViewModel?.SecondaryTimerAction();

    private void TimerModeCountdown_Checked(object sender, RoutedEventArgs e)
    {
        if (ViewModel is not null) ViewModel.TimerCountUp = false;
    }

    private void TimerModeCountUp_Checked(object sender, RoutedEventArgs e)
    {
        if (ViewModel is not null) ViewModel.TimerCountUp = true;
    }

    private void EnterImmersive_Click(object sender, RoutedEventArgs e)
    {
        if (ViewModel is null)
        {
            return;
        }

        if (_immersiveWindow is { IsLoaded: true })
        {
            _immersiveWindow.Activate();
            return;
        }

        // 使用非模态 Show()，避免阻塞同进程的置顶悬浮窗（OverlayWindow）操作
        var window = new ImmersiveFocusWindow(ViewModel);
        window.Closed += (_, _) => _immersiveWindow = null;
        _immersiveWindow = window;
        window.Show();
        window.Activate();
    }

    private void Minutes_PreviewTextInput(object sender, TextCompositionEventArgs e)
    {
        foreach (var character in e.Text)
        {
            if (!char.IsDigit(character))
            {
                e.Handled = true;
                return;
            }
        }
    }

    private void Minutes_LostFocus(object sender, RoutedEventArgs e)
    {
        if (sender is not TextBox box ||
            box.GetBindingExpression(TextBox.TextProperty) is not { } binding)
        {
            return;
        }

        binding.UpdateSource();
        if (binding.HasError || string.IsNullOrWhiteSpace(box.Text))
        {
            binding.UpdateTarget();
        }
    }
}
