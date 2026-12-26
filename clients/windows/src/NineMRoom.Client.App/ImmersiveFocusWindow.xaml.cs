using System.ComponentModel;
using System.IO;
using System.Windows;
using System.Windows.Input;
using System.Windows.Media;
using System.Windows.Media.Imaging;
using System.Windows.Shapes;
using KeyEventArgs = System.Windows.Input.KeyEventArgs;
using MediaColor = System.Windows.Media.Color;
using OpenFileDialog = Microsoft.Win32.OpenFileDialog;
using Point = System.Windows.Point;
using Size = System.Windows.Size;

namespace NineMRoom.Client.App;

public partial class ImmersiveFocusWindow : Window
{
    private readonly MainViewModel _viewModel;
    private bool _initializing = true;

    public ImmersiveFocusWindow(MainViewModel viewModel)
    {
        _viewModel = viewModel;
        InitializeComponent();
        DataContext = viewModel;

        DimSlider.Value = viewModel.ImmersiveDimPercent;
        BlurSlider.Value = viewModel.ImmersiveBlurPx;
        _initializing = false;

        ApplyBackground();
        BuildDialTicks();
        UpdateProgressArc();
        UpdateCaption();

        _viewModel.PropertyChanged += ViewModel_PropertyChanged;
        Closed += (_, _) => _viewModel.PropertyChanged -= ViewModel_PropertyChanged;
    }

    private void BuildDialTicks()
    {
        if (ImmersiveDialTicks is null || ImmersiveDialTicks.Children.Count > 0)
        {
            return;
        }

        const double cx = 230;
        const double cy = 230;
        const double rOuter = 222;
        var brush = System.Windows.Media.Brushes.White;

        for (var i = 0; i < 60; i++)
        {
            var angle = (i * 6.0 - 90.0) * Math.PI / 180.0;
            var major = i % 5 == 0;
            var rInner = major ? 206.0 : 213.0;
            var line = new Line
            {
                X1 = cx + Math.Cos(angle) * rOuter,
                Y1 = cy + Math.Sin(angle) * rOuter,
                X2 = cx + Math.Cos(angle) * rInner,
                Y2 = cy + Math.Sin(angle) * rInner,
                Stroke = brush,
                StrokeThickness = major ? 2.2 : 1.3,
                StrokeStartLineCap = PenLineCap.Round,
                StrokeEndLineCap = PenLineCap.Round,
                Opacity = major ? 0.62 : 0.28
            };
            ImmersiveDialTicks.Children.Add(line);
        }
    }

    private void ViewModel_PropertyChanged(object? sender, PropertyChangedEventArgs e)
    {
        if (e.PropertyName is nameof(MainViewModel.TimerText)
            or nameof(MainViewModel.TimerProgressFraction)
            or nameof(MainViewModel.TimerPhaseText)
            or nameof(MainViewModel.ActiveTodoText))
        {
            UpdateProgressArc();
            UpdateCaption();
        }
    }

    private void UpdateCaption()
    {
        var todo = _viewModel.ActiveTodoText;
        CaptionText.Text = string.IsNullOrWhiteSpace(todo)
            ? _viewModel.TimerPhaseText
            : $"{_viewModel.TimerPhaseText}  {todo}";
    }

    private void UpdateProgressArc()
    {
        var fraction = Math.Clamp(_viewModel.TimerProgressFraction, 0.0, 1.0);
        if (fraction <= 0.001)
        {
            ProgressArc.Data = null;
            return;
        }

        const double cx = 230;
        const double cy = 230;
        const double r = 183;

        if (fraction >= 0.999)
        {
            ProgressArc.Data = new EllipseGeometry(new Point(cx, cy), r, r);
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
        ProgressArc.Data = geo;
    }

    private void ApplyBackground()
    {
        var mode = _viewModel.ImmersiveBgMode;
        var dim = Math.Clamp(_viewModel.ImmersiveDimPercent, 0, 75);
        var blur = Math.Clamp(_viewModel.ImmersiveBlurPx, 0, 24);

        DimValueText.Text = $"{dim}%";
        BlurValueText.Text = $"{blur} px";
        BgBlurEffect.Radius = mode == "minimal" ? 0 : blur;

        var alpha = mode == "minimal" ? (byte)0 : (byte)Math.Round(dim / 100.0 * 255.0);
        ScrimOverlay.Background = new SolidColorBrush(MediaColor.FromArgb(alpha, 0, 0, 0));

        BgCustomImage.Visibility = Visibility.Collapsed;
        BgGradientBorder.Visibility = Visibility.Visible;

        if (mode == "uploaded" &&
            !string.IsNullOrWhiteSpace(_viewModel.ImmersiveCustomImagePath) &&
            File.Exists(_viewModel.ImmersiveCustomImagePath))
        {
            try
            {
                var bmp = new BitmapImage();
                bmp.BeginInit();
                bmp.UriSource = new Uri(_viewModel.ImmersiveCustomImagePath, UriKind.Absolute);
                bmp.CacheOption = BitmapCacheOption.OnLoad;
                bmp.DecodePixelWidth = 1920;
                bmp.EndInit();
                bmp.Freeze();
                BgCustomImage.Source = bmp;
                BgCustomImage.Visibility = Visibility.Visible;
                BgGradientBorder.Visibility = Visibility.Collapsed;
                return;
            }
            catch
            {
                // 回退渐变背景
            }
        }

        if (mode == "follow" && _viewModel.BackgroundImage is not null)
        {
            BgCustomImage.Source = _viewModel.BackgroundImage;
            BgCustomImage.Visibility = Visibility.Visible;
            BgGradientBorder.Visibility = Visibility.Collapsed;
            return;
        }

        BgGradientBorder.Background = mode switch
        {
            "midnight" => new LinearGradientBrush(
                new GradientStopCollection
                {
                    new(MediaColor.FromRgb(7, 13, 31), 0.0),
                    new(MediaColor.FromRgb(22, 39, 79), 0.55),
                    new(MediaColor.FromRgb(43, 74, 120), 1.0)
                },
                new Point(0, 0),
                new Point(1, 1)),
            "minimal" => new SolidColorBrush(MediaColor.FromRgb(17, 18, 22)),
            _ => new LinearGradientBrush(
                new GradientStopCollection
                {
                    new(MediaColor.FromRgb(29, 17, 43), 0.0),
                    new(MediaColor.FromRgb(75, 37, 84), 0.45),
                    new(MediaColor.FromRgb(180, 91, 116), 0.82),
                    new(MediaColor.FromRgb(240, 165, 148), 1.0)
                },
                new Point(0, 0),
                new Point(1, 1))
        };
    }

    private void Window_KeyDown(object sender, KeyEventArgs e)
    {
        if (e.Key == Key.Escape)
        {
            Close();
        }
        else if (e.Key == Key.Space)
        {
            _viewModel.ToggleTimer();
            e.Handled = true;
        }
    }

    private void Exit_Click(object sender, RoutedEventArgs e) => Close();

    private void ToggleBgMenu_Click(object sender, RoutedEventArgs e)
    {
        BgMenuPanel.Visibility = BgMenuPanel.Visibility == Visibility.Visible
            ? Visibility.Collapsed
            : Visibility.Visible;
    }

    private void BgPreset_Click(object sender, RoutedEventArgs e)
    {
        if (sender is FrameworkElement { Tag: string mode })
        {
            _viewModel.ImmersiveBgMode = mode;
            ApplyBackground();
        }
    }

    private void PickLocalBg_Click(object sender, RoutedEventArgs e)
    {
        var dialog = new OpenFileDialog
        {
            Title = "选择沉浸专注背景图",
            Filter = "图片文件|*.png;*.jpg;*.jpeg;*.webp;*.bmp"
        };
        if (dialog.ShowDialog(this) == true)
        {
            double? screenAspect = ActualWidth > 100 && ActualHeight > 100
                ? ActualWidth / ActualHeight
                : 16.0 / 9.0;
            var cropper = new WallpaperCropDialog(dialog.FileName, screenAspect, "裁剪沉浸专注背景")
            {
                Owner = this
            };
            if (cropper.ShowDialog() == true)
            {
                if (cropper.UseOriginal)
                {
                    _viewModel.SetImmersiveCustomImageFromFile(dialog.FileName);
                    ApplyBackground();
                }
                else if (!string.IsNullOrWhiteSpace(cropper.CroppedTempFilePath))
                {
                    try
                    {
                        _viewModel.SetImmersiveCustomImageFromFile(cropper.CroppedTempFilePath);
                        ApplyBackground();
                    }
                    finally
                    {
                        try { File.Delete(cropper.CroppedTempFilePath); } catch { }
                    }
                }
            }
        }
    }

    private void DimSlider_ValueChanged(object sender, RoutedPropertyChangedEventArgs<double> e)
    {
        if (_initializing) return;
        _viewModel.ImmersiveDimPercent = (int)Math.Round(e.NewValue);
        ApplyBackground();
    }

    private void BlurSlider_ValueChanged(object sender, RoutedPropertyChangedEventArgs<double> e)
    {
        if (_initializing) return;
        _viewModel.ImmersiveBlurPx = (int)Math.Round(e.NewValue);
        ApplyBackground();
    }

    private void ToggleTimer_Click(object sender, RoutedEventArgs e) => _viewModel.ToggleTimer();

    private void ResetTimer_Click(object sender, RoutedEventArgs e) => _viewModel.SecondaryTimerAction();
}
