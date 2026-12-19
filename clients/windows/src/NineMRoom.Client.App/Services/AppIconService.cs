using System.Drawing;
using System.Drawing.Drawing2D;
using System.Runtime.InteropServices;
using System.Windows;
using System.Windows.Interop;
using System.Windows.Media;
using System.Windows.Media.Imaging;
using WpfApplication = System.Windows.Application;

namespace NineMRoom.Client.App;

public static class AppIconService
{
    public const string StandardId = "standard";
    public const string MiyuId = "miyu";

    private const uint WmSetIcon = 0x0080;
    private const int IconSmall = 0;
    private const int IconBig = 1;
    private const int GclpHIcon = -14;
    private const int GclpHIconSm = -34;

    private static BitmapImage? _standardImage;
    private static BitmapImage? _miyuImage;
    private static IntPtr _windowBigHicon;
    private static IntPtr _windowSmallHicon;

    [DllImport("user32.dll", CharSet = CharSet.Auto)]
    private static extern IntPtr SendMessage(IntPtr hWnd, uint msg, IntPtr wParam, IntPtr lParam);

    [DllImport("user32.dll", EntryPoint = "SetClassLongPtrW", SetLastError = true)]
    private static extern IntPtr SetClassLongPtr64(IntPtr hWnd, int nIndex, IntPtr dwNewLong);

    [DllImport("user32.dll", SetLastError = true)]
    private static extern bool DestroyIcon(IntPtr hIcon);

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

    public static void ApplyToWindow(Window window, string? iconId)
    {
        try
        {
            window.Icon = GetMarkImage(iconId);
        }
        catch (Exception ex)
        {
            LogService.Write($"wpf window icon failed: {ex.Message}");
        }

        var hwnd = new WindowInteropHelper(window).Handle;
        if (hwnd == IntPtr.Zero)
        {
            return;
        }

        try
        {
            var newBig = CreateHicon(iconId, 64);
            var newSmall = CreateHicon(iconId, 32);

            if (newBig != IntPtr.Zero)
            {
                SendMessage(hwnd, WmSetIcon, new IntPtr(IconBig), newBig);
                if (IntPtr.Size == 8)
                {
                    SetClassLongPtr64(hwnd, GclpHIcon, newBig);
                }
            }

            if (newSmall != IntPtr.Zero)
            {
                SendMessage(hwnd, WmSetIcon, new IntPtr(IconSmall), newSmall);
                if (IntPtr.Size == 8)
                {
                    SetClassLongPtr64(hwnd, GclpHIconSm, newSmall);
                }
            }

            var oldBig = _windowBigHicon;
            var oldSmall = _windowSmallHicon;
            _windowBigHicon = newBig;
            _windowSmallHicon = newSmall;

            if (oldBig != IntPtr.Zero && oldBig != newBig)
            {
                DestroyIcon(oldBig);
            }

            if (oldSmall != IntPtr.Zero && oldSmall != newSmall)
            {
                DestroyIcon(oldSmall);
            }
        }
        catch (Exception ex)
        {
            LogService.Write($"win32 taskbar icon update failed: {ex.Message}");
        }
    }

    public static Icon CreateSystemDrawingIcon(string? iconId, out IntPtr handle)
    {
        handle = CreateHicon(iconId, 32);
        return Icon.FromHandle(handle);
    }

    private static IntPtr CreateHicon(string? iconId, int size)
    {
        try
        {
            var streamInfo = WpfApplication.GetResourceStream(GetResourceUri(iconId));
            if (streamInfo is not null)
            {
                using var stream = streamInfo.Stream;
                using var raw = new Bitmap(stream);
                using var resized = new Bitmap(size, size, System.Drawing.Imaging.PixelFormat.Format32bppArgb);
                using (var g = Graphics.FromImage(resized))
                {
                    g.Clear(System.Drawing.Color.Transparent);
                    g.SmoothingMode = SmoothingMode.HighQuality;
                    g.InterpolationMode = InterpolationMode.HighQualityBicubic;
                    g.PixelOffsetMode = PixelOffsetMode.HighQuality;
                    g.DrawImage(raw, 0, 0, size, size);
                }

                return resized.GetHicon();
            }
        }
        catch (Exception ex)
        {
            LogService.Write($"app icon load failed: {ex.Message}");
        }

        using var fallback = new Bitmap(size, size);
        using (var graphics = Graphics.FromImage(fallback))
        {
            graphics.SmoothingMode = SmoothingMode.AntiAlias;
            using var brush = new SolidBrush(System.Drawing.Color.FromArgb(0xF0, 0x6C, 0x9B));
            graphics.FillEllipse(brush, 1, 1, size - 2, size - 2);
        }

        return fallback.GetHicon();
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
