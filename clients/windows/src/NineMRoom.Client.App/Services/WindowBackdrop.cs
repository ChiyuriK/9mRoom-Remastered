using System.Runtime.InteropServices;
using System.Windows;
using System.Windows.Interop;

namespace NineMRoom.Client.App;

internal static class WindowBackdrop
{
    private const int DwmwaUseImmersiveDarkMode = 20;
    private const int DwmwaWindowCornerPreference = 33;
    private const int DwmWindowCornerRound = 2;

    public static void Apply(Window window)
    {
        var handle = new WindowInteropHelper(window).Handle;
        if (handle == IntPtr.Zero)
        {
            return;
        }

        SetDarkMode(window, !ThemeService.IsCurrentLight);

        // 仅启用 Win11 原生圆角窗口，不再调用 DwmExtendFrameIntoClientArea(-1) / Mica：
        // 主窗口本身使用不透明主题底色与自定义壁纸，延伸 DWM 玻璃帧会导致 WPF 的
        // Opacity 动画与 DropShadowEffect 写穿窗口 Alpha 通道，在浅色模式下出现白底方块与实心灰块。
        var corner = DwmWindowCornerRound;
        DwmSetWindowAttribute(handle, DwmwaWindowCornerPreference, ref corner, sizeof(int));
    }

    public static void SetDarkMode(Window window, bool dark)
    {
        var handle = new WindowInteropHelper(window).Handle;
        if (handle == IntPtr.Zero)
        {
            return;
        }

        var flag = dark ? 1 : 0;
        DwmSetWindowAttribute(handle, DwmwaUseImmersiveDarkMode, ref flag, sizeof(int));
    }

    [DllImport("dwmapi.dll")]
    private static extern int DwmSetWindowAttribute(IntPtr hwnd, int attribute, ref int value, int size);
}
