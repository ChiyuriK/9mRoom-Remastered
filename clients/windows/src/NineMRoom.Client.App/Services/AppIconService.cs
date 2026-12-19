using System.Drawing;
using System.Drawing.Drawing2D;
using System.Windows;
using System.Windows.Media;
using System.Windows.Media.Imaging;
using WpfApplication = System.Windows.Application;

namespace NineMRoom.Client.App;

public static class AppIconService
{
    public const string StandardId = "standard";
    public const string MiyuId = "miyu";

    private static BitmapImage? _standardImage;
    private static BitmapImage? _miyuImage;

    public static string Normalize(string? iconId) =>
        string.Equals(iconId, MiyuId, StringComparison.OrdinalIgnoreCase) ? MiyuId : StandardId;

    public static Uri GetResourceUri(string? iconId)
    {
        var normalized = Normalize(iconId);
        var file = normalized == MiyuId ? "icon-miyu.png" : "icon-standard.png";
        return new Uri($"pack://application:,,,/Assets/{file}", UriKind.Absolute);
    }

    public static ImageSource GetMarkImage(string? iconId)
    {
        var normalized = Normalize(iconId);
        if (normalized == MiyuId)
        {
            return _miyuImage ??= LoadFrozenBitmap(GetResourceUri(MiyuId));
        }

        return _standardImage ??= LoadFrozenBitmap(GetResourceUri(StandardId));
    }

    public static Icon CreateSystemDrawingIcon(string? iconId, out IntPtr handle)
    {
        try
        {
            var streamInfo = WpfApplication.GetResourceStream(GetResourceUri(iconId));
            if (streamInfo is not null)
            {
                using var stream = streamInfo.Stream;
                using var raw = new Bitmap(stream);
                using var resized = new Bitmap(32, 32, System.Drawing.Imaging.PixelFormat.Format32bppArgb);
                using (var g = Graphics.FromImage(resized))
                {
                    g.Clear(System.Drawing.Color.Transparent);
                    g.SmoothingMode = SmoothingMode.HighQuality;
                    g.InterpolationMode = InterpolationMode.HighQualityBicubic;
                    g.PixelOffsetMode = PixelOffsetMode.HighQuality;
                    g.DrawImage(raw, 0, 0, 32, 32);
                }

                handle = resized.GetHicon();
                return Icon.FromHandle(handle);
            }
        }
        catch (Exception ex)
        {
            LogService.Write($"app icon load failed: {ex.Message}");
        }

        using var fallback = new Bitmap(32, 32);
        using (var graphics = Graphics.FromImage(fallback))
        {
            graphics.SmoothingMode = SmoothingMode.AntiAlias;
            using var brush = new SolidBrush(System.Drawing.Color.FromArgb(0xF0, 0x6C, 0x9B));
            graphics.FillEllipse(brush, 1, 1, 30, 30);
        }

        handle = fallback.GetHicon();
        return Icon.FromHandle(handle);
    }

    private static BitmapImage LoadFrozenBitmap(Uri uri)
    {
        var bmp = new BitmapImage();
        bmp.BeginInit();
        bmp.UriSource = uri;
        bmp.CacheOption = BitmapCacheOption.OnLoad;
        bmp.EndInit();
        bmp.Freeze();
        return bmp;
    }
}
