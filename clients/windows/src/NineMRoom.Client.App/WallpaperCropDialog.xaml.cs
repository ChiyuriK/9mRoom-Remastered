using System.IO;
using System.Windows;
using System.Windows.Input;
using System.Windows.Media;
using System.Windows.Media.Imaging;
using NineMRoom.Client.App.Controls;
using MouseEventArgs = System.Windows.Input.MouseEventArgs;
using Point = System.Windows.Point;

namespace NineMRoom.Client.App;

public partial class WallpaperCropDialog : Window
{
    private const double MaxViewportWidth = 680;
    private const double MaxViewportHeight = 360;
    private const double MaxOutputLongEdge = 2560;

    private readonly double _windowAspect;
    private BitmapSource? _source;
    private double _viewportWidth = 620;
    private double _viewportHeight = 348;
    private double _zoom = 1;
    private double _baseScale = 1;
    private double _translateX;
    private double _translateY;
    private Point _dragStart;
    private double _dragTranslateX;
    private double _dragTranslateY;
    private bool _dragging;
    private bool _suppressZoom;
    private string _activeRatioTag = "window";

    public WallpaperCropDialog(string path, double? windowAspect = null, string? title = null)
    {
        InitializeComponent();
        _windowAspect = windowAspect is > 0.3 and < 4.0 ? windowAspect.Value : 16.0 / 9.0;
        if (!string.IsNullOrWhiteSpace(title))
        {
            Title = title;
            DialogTitleText.Text = title;
        }

        Load(path);
        Loaded += (_, _) =>
        {
            ApplyAspectTag(_activeRatioTag);
        };
    }

    public bool UseOriginal { get; private set; }
    public string? CroppedTempFilePath { get; private set; }

    private void Load(string path)
    {
        try
        {
            using var stream = File.OpenRead(path);
            var image = new BitmapImage();
            image.BeginInit();
            image.CacheOption = BitmapCacheOption.OnLoad;
            image.CreateOptions = BitmapCreateOptions.IgnoreColorProfile;
            image.StreamSource = stream;
            image.EndInit();
            image.Freeze();

            _source = image;
            CropImage.Source = image;
            CropImage.Width = image.PixelWidth;
            CropImage.Height = image.PixelHeight;
        }
        catch
        {
            _source = null;
        }
    }

    private void ApplyAspectTag(string tag)
    {
        _activeRatioTag = tag;
        var ratio = tag switch
        {
            "16:9" => 16.0 / 9.0,
            "16:10" => 16.0 / 10.0,
            "4:3" => 4.0 / 3.0,
            "9:16" => 9.0 / 16.0,
            "original" => _source is not null && _source.PixelHeight > 0
                ? (double)_source.PixelWidth / _source.PixelHeight
                : _windowAspect,
            _ => _windowAspect
        };

        ratio = Math.Clamp(ratio, 0.35, 3.2);
        if (MaxViewportWidth / MaxViewportHeight >= ratio)
        {
            _viewportHeight = MaxViewportHeight;
            _viewportWidth = Math.Round(_viewportHeight * ratio);
        }
        else
        {
            _viewportWidth = MaxViewportWidth;
            _viewportHeight = Math.Round(_viewportWidth / ratio);
        }

        CropFrameBorder.Width = _viewportWidth;
        CropFrameBorder.Height = _viewportHeight;
        CropViewport.Width = _viewportWidth;
        CropViewport.Height = _viewportHeight;
        CropCanvas.Width = _viewportWidth;
        CropCanvas.Height = _viewportHeight;

        UpdateRatioButtons();
        FitToViewport();
        ApplyTransform();
    }

    private void UpdateRatioButtons()
    {
        var tonal = TryFindResource("M3FilledTonalButton") as Style;
        var outlined = TryFindResource("M3OutlinedButton") as Style;
        if (tonal is null || outlined is null) return;

        M3Button[] buttons = { RatioWindowBtn, Ratio169Btn, Ratio1610Btn, Ratio43Btn, Ratio916Btn, RatioOriginalBtn };
        foreach (var btn in buttons)
        {
            var isCurrent = string.Equals(btn.Tag as string, _activeRatioTag, StringComparison.Ordinal);
            btn.Style = isCurrent ? tonal : outlined;
        }
    }

    private void Ratio_Click(object sender, RoutedEventArgs e)
    {
        if (sender is FrameworkElement { Tag: string tag })
        {
            ApplyAspectTag(tag);
        }
    }

    private void FitToViewport()
    {
        if (_source is null || _source.PixelWidth <= 0 || _source.PixelHeight <= 0)
        {
            return;
        }

        _zoom = 1;
        _suppressZoom = true;
        ZoomSlider.Value = 1;
        _suppressZoom = false;

        _baseScale = Math.Max(_viewportWidth / _source.PixelWidth, _viewportHeight / _source.PixelHeight);
        _translateX = (_viewportWidth - _source.PixelWidth * _baseScale) / 2;
        _translateY = (_viewportHeight - _source.PixelHeight * _baseScale) / 2;
    }

    private void ApplyTransform()
    {
        if (_source is null)
        {
            return;
        }

        var scale = _baseScale * _zoom;
        ImageScale.ScaleX = scale;
        ImageScale.ScaleY = scale;
        ClampTranslation(scale);
        ImageTranslate.X = _translateX;
        ImageTranslate.Y = _translateY;
        ZoomValueText.Text = $"{_zoom:0.00}x";
    }

    private void ClampTranslation(double scale)
    {
        if (_source is null)
        {
            return;
        }

        var minX = Math.Min(0, _viewportWidth - _source.PixelWidth * scale);
        var minY = Math.Min(0, _viewportHeight - _source.PixelHeight * scale);
        _translateX = Math.Clamp(_translateX, minX, 0);
        _translateY = Math.Clamp(_translateY, minY, 0);
    }

    private void ZoomSlider_ValueChanged(object sender, RoutedPropertyChangedEventArgs<double> e)
    {
        if (_source is null || _baseScale <= 0 || ZoomSlider is null || _suppressZoom)
        {
            return;
        }

        var oldScale = _baseScale * _zoom;
        var centerX = (_viewportWidth / 2 - _translateX) / oldScale;
        var centerY = (_viewportHeight / 2 - _translateY) / oldScale;

        _zoom = e.NewValue;
        var newScale = _baseScale * _zoom;
        _translateX = _viewportWidth / 2 - centerX * newScale;
        _translateY = _viewportHeight / 2 - centerY * newScale;
        ApplyTransform();
    }

    private void CropViewport_MouseLeftButtonDown(object sender, MouseButtonEventArgs e)
    {
        if (_source is null)
        {
            return;
        }

        _dragging = true;
        _dragStart = e.GetPosition(CropViewport);
        _dragTranslateX = _translateX;
        _dragTranslateY = _translateY;
        CropViewport.CaptureMouse();
        e.Handled = true;
    }

    private void CropViewport_MouseMove(object sender, MouseEventArgs e)
    {
        if (!_dragging || _source is null)
        {
            return;
        }

        var point = e.GetPosition(CropViewport);
        _translateX = _dragTranslateX + (point.X - _dragStart.X);
        _translateY = _dragTranslateY + (point.Y - _dragStart.Y);
        var scale = _baseScale * _zoom;
        ClampTranslation(scale);
        ImageTranslate.X = _translateX;
        ImageTranslate.Y = _translateY;
    }

    private void CropViewport_MouseLeftButtonUp(object sender, MouseButtonEventArgs e)
    {
        _dragging = false;
        CropViewport.ReleaseMouseCapture();
    }

    private void CropViewport_PreviewMouseWheel(object sender, MouseWheelEventArgs e)
    {
        if (_source is null || _baseScale <= 0 || e.Delta == 0)
        {
            return;
        }

        var oldScale = _baseScale * _zoom;
        var point = e.GetPosition(CropViewport);
        var factor = e.Delta > 0 ? 1.12 : 1 / 1.12;
        var zoom = Math.Clamp(_zoom * factor, ZoomSlider.Minimum, ZoomSlider.Maximum);
        if (Math.Abs(zoom - _zoom) < 0.001)
        {
            e.Handled = true;
            return;
        }

        var newScale = _baseScale * zoom;
        _translateX = point.X - (point.X - _translateX) * (newScale / oldScale);
        _translateY = point.Y - (point.Y - _translateY) * (newScale / oldScale);
        _zoom = zoom;

        _suppressZoom = true;
        ZoomSlider.Value = zoom;
        _suppressZoom = false;

        ApplyTransform();
        e.Handled = true;
    }

    private string? SaveCroppedTempFile()
    {
        if (_source is null || _baseScale <= 0)
        {
            return null;
        }

        var scale = _baseScale * _zoom;
        var cropW = Math.Min(_viewportWidth / scale, _source.PixelWidth);
        var cropH = Math.Min(_viewportHeight / scale, _source.PixelHeight);
        var left = Math.Clamp(-_translateX / scale, 0, Math.Max(0, _source.PixelWidth - cropW));
        var top = Math.Clamp(-_translateY / scale, 0, Math.Max(0, _source.PixelHeight - cropH));

        var x = (int)Math.Round(left);
        var y = (int)Math.Round(top);
        var w = Math.Max(1, Math.Min((int)Math.Round(cropW), _source.PixelWidth - x));
        var h = Math.Max(1, Math.Min((int)Math.Round(cropH), _source.PixelHeight - y));

        try
        {
            BitmapSource output = new CroppedBitmap(_source, new Int32Rect(x, y, w, h));
            var longEdge = Math.Max(w, h);
            if (longEdge > MaxOutputLongEdge)
            {
                var downScale = MaxOutputLongEdge / longEdge;
                output = new TransformedBitmap(output, new ScaleTransform(downScale, downScale));
            }
            output.Freeze();

            var tempFile = Path.Combine(Path.GetTempPath(), $"9mroom_wall_crop_{Guid.NewGuid():N}.jpg");
            var encoder = new JpegBitmapEncoder { QualityLevel = 92 };
            encoder.Frames.Add(BitmapFrame.Create(output));
            using var fs = File.Create(tempFile);
            encoder.Save(fs);
            return tempFile;
        }
        catch
        {
            return null;
        }
    }

    private void Confirm_Click(object sender, RoutedEventArgs e)
    {
        CroppedTempFilePath = SaveCroppedTempFile();
        if (string.IsNullOrWhiteSpace(CroppedTempFilePath))
        {
            return;
        }

        UseOriginal = false;
        DialogResult = true;
    }

    private void UseOriginal_Click(object sender, RoutedEventArgs e)
    {
        UseOriginal = true;
        DialogResult = true;
    }

    private void Cancel_Click(object sender, RoutedEventArgs e) => DialogResult = false;

    private void TitleBar_MouseLeftButtonDown(object sender, MouseButtonEventArgs e)
    {
        if (e.ButtonState == MouseButtonState.Pressed)
        {
            DragMove();
        }
    }
}
