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

    public FocusView()
    {
        InitializeComponent();
        DataContextChanged += OnDataContextChanged;
        Loaded += (_, _) =>
        {
            BuildDialTicks();
            UpdateDialArc();
        };
    }

    private void BuildDialTicks()
    {
        var canvas = FindDescendant<Canvas>(this, "PartDialTicks");
        if (canvas is null || canvas.Children.Count > 0)
        {
            return;
        }

        const double cx = 138;
        const double cy = 138;
        const double rOuter = 132;
        var brush = TryFindResource("BrushOnSurfaceVariant") as System.Windows.Media.Brush
                    ?? System.Windows.Media.Brushes.Gray;

        for (var i = 0; i < 60; i++)
        {
            var angle = (i * 6.0 - 90.0) * Math.PI / 180.0;
            var major = i % 5 == 0;
            var rInner = major ? 122.0 : 126.0;
            var line = new Line
            {
                X1 = cx + Math.Cos(angle) * rOuter,
                Y1 = cy + Math.Sin(angle) * rOuter,
                X2 = cx + Math.Cos(angle) * rInner,
                Y2 = cy + Math.Sin(angle) * rInner,
                Stroke = brush,
                StrokeThickness = major ? 1.6 : 1.0,
                Opacity = major ? 0.48 : 0.22
            };
            canvas.Children.Add(line);
        }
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
        var arc = FindDescendant<Path>(this, "PartProgressArc");
        if (arc is null || ViewModel is null)
        {
            return;
        }

        var fraction = Math.Clamp(ViewModel.TimerProgressFraction, 0.0, 1.0);
        if (fraction <= 0.001)
        {
            arc.Data = null;
            return;
        }

        const double cx = 138;
        const double cy = 138;
        const double r = 107.5;

        if (fraction >= 0.999)
        {
            arc.Data = new EllipseGeometry(new Point(cx, cy), r, r);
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
        arc.Data = geo;
    }

    private static T? FindDescendant<T>(DependencyObject root, string name) where T : FrameworkElement
    {
        var count = VisualTreeHelper.GetChildrenCount(root);
        for (var i = 0; i < count; i++)
        {
            var child = VisualTreeHelper.GetChild(root, i);
            if (child is T fe && fe.Name == name)
            {
                return fe;
            }

            var match = FindDescendant<T>(child, name);
            if (match is not null)
            {
                return match;
            }
        }

        return null;
    }

    private void TimerToggle_Click(object sender, RoutedEventArgs e) => ViewModel?.ToggleTimer();

    private void TimerReset_Click(object sender, RoutedEventArgs e) => ViewModel?.ResetTimer();

    private void EnterImmersive_Click(object sender, RoutedEventArgs e)
    {
        if (ViewModel is null)
        {
            return;
        }

        var window = new ImmersiveFocusWindow(ViewModel)
        {
            Owner = Window.GetWindow(this)
        };
        window.ShowDialog();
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
