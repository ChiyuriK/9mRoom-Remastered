using System.Windows;
using System.Windows.Media;
using MaterialDesignThemes.Wpf;
using Microsoft.Win32;
using MediaColor = System.Windows.Media.Color;
using MediaColorConverter = System.Windows.Media.ColorConverter;
using WpfApplication = System.Windows.Application;

namespace NineMRoom.Client.App;

public static class ThemeService
{
    public const string ModeSystem = "system";
    public const string ModeLight = "light";
    public const string ModeDark = "dark";

    public const string PresetSakura = "sakura";
    public const string PresetStarry = "starry";
    public const string PresetMatcha = "matcha";
    public const string PresetStrategy = "strategy";

    private static ResourceDictionary? _tokenDictionary;

    public static bool IsCurrentLight { get; private set; }
    public static string CurrentPreset { get; private set; } = PresetSakura;

    public static string NormalizeMode(string? mode) => mode?.Trim().ToLowerInvariant() switch
    {
        ModeLight => ModeLight,
        ModeDark => ModeDark,
        _ => ModeSystem,
    };

    public static string NormalizePreset(string? preset) => preset?.Trim().ToLowerInvariant() switch
    {
        PresetStarry => PresetStarry,
        PresetMatcha => PresetMatcha,
        PresetStrategy => PresetStrategy,
        _ => PresetSakura,
    };

    public static bool IsSystemLight()
    {
        try
        {
            using var key = Registry.CurrentUser.OpenSubKey(@"Software\Microsoft\Windows\CurrentVersion\Themes\Personalize");
            if (key?.GetValue("AppsUseLightTheme") is int value)
            {
                return value != 0;
            }
        }
        catch
        {
        }

        return false;
    }

    public static bool IsLight(string? themeMode) => NormalizeMode(themeMode) switch
    {
        ModeLight => true,
        ModeDark => false,
        _ => IsSystemLight(),
    };

    public static void Apply(string? themeMode, string? presetId = null)
    {
        var dictionaries = WpfApplication.Current.Resources.MergedDictionaries;
        if (_tokenDictionary is null)
        {
            _tokenDictionary = new ResourceDictionary
            {
                Source = new Uri("pack://application:,,,/Themes/Tokens.xaml", UriKind.Absolute)
            };
            // BAML-loaded SolidColorBrushes are frozen; replace them with mutable instances
            // BEFORE any view or M3 style resolves StaticResource Brush*, so in-place Color
            // updates repaint every surface and background live without restarting.
            var keys = _tokenDictionary.Keys.Cast<object>().ToList();
            foreach (var key in keys)
            {
                if (key is string s && s.StartsWith("Brush", StringComparison.Ordinal)
                    && _tokenDictionary[key] is SolidColorBrush b && b.IsFrozen)
                {
                    _tokenDictionary[key] = new SolidColorBrush(b.Color);
                }
            }

            dictionaries.Add(_tokenDictionary);
            dictionaries.Add(new ResourceDictionary
            {
                Source = new Uri("pack://application:,,,/Themes/M3.xaml", UriKind.Absolute)
            });
        }

        ApplyLive(themeMode, presetId);
    }

    public static void ApplyLive(string? themeMode, string? presetId)
    {
        var light = IsLight(themeMode);
        IsCurrentLight = light;
        var preset = NormalizePreset(presetId);
        CurrentPreset = preset;
        var tokens = GetPalette(preset, light);

        NativeTheme.SetDarkMenus(!light);
        if (WpfApplication.Current is not null)
        {
            foreach (Window win in WpfApplication.Current.Windows)
            {
                WindowBackdrop.SetDarkMode(win, !light);
            }
        }

        try
        {
            var palette = new PaletteHelper();
            var current = palette.GetTheme();
            current.SetBaseTheme(light ? BaseTheme.Light : BaseTheme.Dark);
            current.SetPrimaryColor(ParseColor(tokens["Primary"]));
            current.SetSecondaryColor(ParseColor(tokens["Secondary"]));
            palette.SetTheme(current);
        }
        catch (Exception ex)
        {
            LogService.Write($"theme palette update failed: {ex.Message}");
        }

        if (_tokenDictionary is null)
        {
            return;
        }

        foreach (var (name, hex) in tokens)
        {
            var color = ParseColor(hex);
            var colorKey = $"Color{name}";
            var brushKey = $"Brush{name}";

            _tokenDictionary[colorKey] = color;

            if (_tokenDictionary.Contains(brushKey) && _tokenDictionary[brushKey] is SolidColorBrush existing && !existing.IsFrozen)
            {
                existing.Color = color;
            }
            else
            {
                _tokenDictionary[brushKey] = new SolidColorBrush(color);
            }
        }
    }

    private static MediaColor ParseColor(string hex) =>
        (MediaColor)MediaColorConverter.ConvertFromString(hex);

    public static OverlayTheme BuildCurrentOverlayTheme()
    {
        var tokens = GetPalette(CurrentPreset, IsCurrentLight);
        var surfaceHex = tokens["SurfaceContainerLow"].TrimStart('#');
        var primaryHex = tokens["Primary"].TrimStart('#');
        var bgAlpha = IsCurrentLight ? "E8" : "E2";
        var borderAlpha = IsCurrentLight ? "55" : "4D";

        return new OverlayTheme
        {
            Name = "跟随主题",
            Layout = "twoLine",
            Width = 420,
            Background = $"#{bgAlpha}{surfaceHex}",
            Border = $"#{borderAlpha}{primaryHex}",
            Text = tokens["OnSurface"],
            Muted = tokens["OnSurfaceVariant"],
            FontSize = 12,
            FontWeight = "SemiBold",
            FontFamily = "Segoe UI",
            CornerRadius = 14,
            Padding = 12,
            BorderThickness = 1,
            ShowHeader = true,
            Position = "bottomRight",
        };
    }

    private static Dictionary<string, string> GetPalette(string preset, bool light) => (preset, light) switch
    {
        (PresetStarry, false) => Build(
            primary: "#A8C0FF", onPrimary: "#0C2A65", primaryContainer: "#244286", onPrimaryContainer: "#DAE2FF",
            secondary: "#BFC6DC", onSecondary: "#293042", secondaryContainer: "#3F4759", onSecondaryContainer: "#DBE2F9",
            tertiary: "#F4C585", onTertiary: "#4A2B00", tertiaryContainer: "#69410C", onTertiaryContainer: "#FFDFBA",
            error: "#FFB4AB", onError: "#690005", errorContainer: "#93000A", onErrorContainer: "#FFDAD6",
            surface: "#0F131C", onSurface: "#E2E5F0", surfaceVariant: "#424758", onSurfaceVariant: "#C2C7D6",
            surfaceBright: "#343A4B", surfaceLowest: "#0A0D14", surfaceLow: "#161B26", surfaceCont: "#1B202D",
            surfaceHigh: "#252B3B", surfaceHighest: "#30374A", outline: "#8C91A2", outlineVariant: "#424758",
            inverseSurface: "#E2E5F0", inverseOnSurface: "#2D313C", inversePrimary: "#3D5BA9",
            focus: "#8DD9AE", brk: "#F4C782", away: "#959CB0", offline: "#7D8394",
            overlaySurface: "#E61B202D", overlayOutline: "#80424758"),

        (PresetStarry, true) => Build(
            primary: "#3D5BA9", onPrimary: "#FFFFFF", primaryContainer: "#DAE2FF", onPrimaryContainer: "#001946",
            secondary: "#565E72", onSecondary: "#FFFFFF", secondaryContainer: "#DBE2F9", onSecondaryContainer: "#131B2C",
            tertiary: "#8E5B1E", onTertiary: "#FFFFFF", tertiaryContainer: "#FFDFBA", onTertiaryContainer: "#2E1600",
            error: "#BA1A1A", onError: "#FFFFFF", errorContainer: "#FFDAD6", onErrorContainer: "#410002",
            surface: "#F8F9FF", onSurface: "#191C22", surfaceVariant: "#DFE3F0", onSurfaceVariant: "#444752",
            surfaceBright: "#F8F9FF", surfaceLowest: "#FFFFFF", surfaceLow: "#F1F3FC", surfaceCont: "#EBEEF8",
            surfaceHigh: "#E4E8F3", surfaceHighest: "#DEE2EE", outline: "#747783", outlineVariant: "#C4C6D4",
            inverseSurface: "#2E313A", inverseOnSurface: "#EFF1FA", inversePrimary: "#A8C0FF",
            focus: "#2C734E", brk: "#9E630F", away: "#5C6170", offline: "#7A7E8C",
            overlaySurface: "#E6F1F3FC", overlayOutline: "#80C4C6D4"),

        (PresetMatcha, false) => Build(
            primary: "#9CD4B4", onPrimary: "#033822", primaryContainer: "#1F5138", onPrimaryContainer: "#BCEFD0",
            secondary: "#B8CCB9", onSecondary: "#24342B", secondaryContainer: "#3A4B40", onSecondaryContainer: "#D4E8DA",
            tertiary: "#E6C2A0", onTertiary: "#442B12", tertiaryContainer: "#5E4226", onTertiaryContainer: "#FCDFC2",
            error: "#FFB4AB", onError: "#690005", errorContainer: "#93000A", onErrorContainer: "#FFDAD6",
            surface: "#121613", onSurface: "#E3E5DF", surfaceVariant: "#424943", onSurfaceVariant: "#C2C8BF",
            surfaceBright: "#363D38", surfaceLowest: "#0D100E", surfaceLow: "#191E1A", surfaceCont: "#1E2420",
            surfaceHigh: "#282F2A", surfaceHighest: "#333B35", outline: "#8C938A", outlineVariant: "#424943",
            inverseSurface: "#E3E5DF", inverseOnSurface: "#2E322E", inversePrimary: "#36694E",
            focus: "#8DD9B0", brk: "#EFC886", away: "#959D94", offline: "#7D857D",
            overlaySurface: "#E61E2420", overlayOutline: "#80424943"),

        (PresetMatcha, true) => Build(
            primary: "#36694E", onPrimary: "#FFFFFF", primaryContainer: "#BCEFD0", onPrimaryContainer: "#002112",
            secondary: "#516358", onSecondary: "#FFFFFF", secondaryContainer: "#D4E8DA", onSecondaryContainer: "#0F1F16",
            tertiary: "#7A5A3A", onTertiary: "#FFFFFF", tertiaryContainer: "#FCDFC2", onTertiaryContainer: "#2B1702",
            error: "#BA1A1A", onError: "#FFFFFF", errorContainer: "#FFDAD6", onErrorContainer: "#410002",
            surface: "#FAF8F2", onSurface: "#1B1D19", surfaceVariant: "#E2E5DC", onSurfaceVariant: "#434942",
            surfaceBright: "#FAF8F2", surfaceLowest: "#FFFFFF", surfaceLow: "#F4F2EA", surfaceCont: "#EEECE3",
            surfaceHigh: "#E8E6DC", surfaceHighest: "#E2E0D5", outline: "#737971", outlineVariant: "#C4C8BE",
            inverseSurface: "#30322E", inverseOnSurface: "#F2F1EA", inversePrimary: "#9CD4B4",
            focus: "#2D6E4C", brk: "#9B6515", away: "#60665E", offline: "#7B8179",
            overlaySurface: "#E6F4F2EA", overlayOutline: "#80C4C8BE"),

        (PresetStrategy, false) => Build(
            primary: "#ECC373", onPrimary: "#462E00", primaryContainer: "#654500", onPrimaryContainer: "#FFDF9E",
            secondary: "#D7C4A7", onSecondary: "#3A2F1B", secondaryContainer: "#52452F", onSecondaryContainer: "#F4E0C2",
            tertiary: "#A6D2B2", onTertiary: "#103822", tertiaryContainer: "#285037", onTertiaryContainer: "#C2EECD",
            error: "#FFB4AB", onError: "#690005", errorContainer: "#93000A", onErrorContainer: "#FFDAD6",
            surface: "#141310", onSurface: "#EAE4DA", surfaceVariant: "#4C463B", onSurfaceVariant: "#CFC6B8",
            surfaceBright: "#3B372F", surfaceLowest: "#0E0D0B", surfaceLow: "#1C1A16", surfaceCont: "#22201B",
            surfaceHigh: "#2D2A24", surfaceHighest: "#38342D", outline: "#999082", outlineVariant: "#4C463B",
            inverseSurface: "#EAE4DA", inverseOnSurface: "#322F2A", inversePrimary: "#8C6216",
            focus: "#8ED6AC", brk: "#F0C674", away: "#9F978A", offline: "#857E72",
            overlaySurface: "#E622201B", overlayOutline: "#804C463B"),

        (PresetStrategy, true) => Build(
            primary: "#8C6216", onPrimary: "#FFFFFF", primaryContainer: "#FFDF9E", onPrimaryContainer: "#2B1B00",
            secondary: "#6B5D45", onSecondary: "#FFFFFF", secondaryContainer: "#F4E0C2", onSecondaryContainer: "#241A08",
            tertiary: "#3F684D", onTertiary: "#FFFFFF", tertiaryContainer: "#C2EECD", onTertiaryContainer: "#00210F",
            error: "#BA1A1A", onError: "#FFFFFF", errorContainer: "#FFDAD6", onErrorContainer: "#410002",
            surface: "#FAF7F0", onSurface: "#1E1B16", surfaceVariant: "#EAE3D5", onSurfaceVariant: "#4D463B",
            surfaceBright: "#FAF7F0", surfaceLowest: "#FFFFFF", surfaceLow: "#F4F0E7", surfaceCont: "#EEE9DE",
            surfaceHigh: "#E7E2D5", surfaceHighest: "#E0DACB", outline: "#7F7668", outlineVariant: "#D0C6B6",
            inverseSurface: "#33302A", inverseOnSurface: "#F4EFE6", inversePrimary: "#ECC373",
            focus: "#2D6E4E", brk: "#9E660B", away: "#6A6357", offline: "#837B6E",
            overlaySurface: "#E6F4F0E7", overlayOutline: "#80D0C6B6"),

        // Default: Sakura Mist (樱雾柔粉)
        (_, true) => Build(
            primary: "#D24B7E", onPrimary: "#FFFFFF", primaryContainer: "#FFD8E6", onPrimaryContainer: "#3E001D",
            secondary: "#7E5263", onSecondary: "#FFFFFF", secondaryContainer: "#FCD9E6", onSecondaryContainer: "#31111F",
            tertiary: "#7D5736", onTertiary: "#FFFFFF", tertiaryContainer: "#FFDCBF", onTertiaryContainer: "#2E1600",
            error: "#BA1A1A", onError: "#FFFFFF", errorContainer: "#FFDAD6", onErrorContainer: "#410002",
            surface: "#FFF7FA", onSurface: "#22191D", surfaceVariant: "#EEDAE2", onSurfaceVariant: "#56424A",
            surfaceBright: "#FFF7FA", surfaceLowest: "#FFFFFF", surfaceLow: "#FDF0F4", surfaceCont: "#F7E8EE",
            surfaceHigh: "#F1DFE6", surfaceHighest: "#EBD7DF", outline: "#8A717B", outlineVariant: "#DEC3CD",
            inverseSurface: "#382D32", inverseOnSurface: "#FCEEF3", inversePrimary: "#FFAAD0",
            focus: "#2E7D57", brk: "#A86416", away: "#6E5D65", offline: "#8A717B",
            overlaySurface: "#E6FDF0F4", overlayOutline: "#80DEC3CD"),

        (_, false) => Build(
            primary: "#FFAAD0", onPrimary: "#5B1033", primaryContainer: "#7A284C", onPrimaryContainer: "#FFD9E7",
            secondary: "#E5BDCB", onSecondary: "#442834", secondaryContainer: "#5C3E4A", onSecondaryContainer: "#FFD9E7",
            tertiary: "#F0BE98", onTertiary: "#49280F", tertiaryContainer: "#633E22", onTertiaryContainer: "#FFDCBF",
            error: "#FFB4AB", onError: "#690005", errorContainer: "#93000A", onErrorContainer: "#FFDAD6",
            surface: "#161115", onSurface: "#EFE1E7", surfaceVariant: "#504048", onSurfaceVariant: "#D4BFC7",
            surfaceBright: "#3E353C", surfaceLowest: "#100C0F", surfaceLow: "#1E181D", surfaceCont: "#241D23",
            surfaceHigh: "#2E262D", surfaceHighest: "#393038", outline: "#9D8891", outlineVariant: "#504048",
            inverseSurface: "#EFE1E7", inverseOnSurface: "#342C31", inversePrimary: "#D24B7E",
            focus: "#8AD8B0", brk: "#F5C989", away: "#A7949E", offline: "#8E7B84",
            overlaySurface: "#E6241D23", overlayOutline: "#80504048"),
    };

    private static Dictionary<string, string> Build(
        string primary, string onPrimary, string primaryContainer, string onPrimaryContainer,
        string secondary, string onSecondary, string secondaryContainer, string onSecondaryContainer,
        string tertiary, string onTertiary, string tertiaryContainer, string onTertiaryContainer,
        string error, string onError, string errorContainer, string onErrorContainer,
        string surface, string onSurface, string surfaceVariant, string onSurfaceVariant,
        string surfaceBright, string surfaceLowest, string surfaceLow, string surfaceCont,
        string surfaceHigh, string surfaceHighest, string outline, string outlineVariant,
        string inverseSurface, string inverseOnSurface, string inversePrimary,
        string focus, string brk, string away, string offline,
        string overlaySurface, string overlayOutline) => new()
    {
        ["Primary"] = primary,
        ["OnPrimary"] = onPrimary,
        ["PrimaryContainer"] = primaryContainer,
        ["OnPrimaryContainer"] = onPrimaryContainer,
        ["Secondary"] = secondary,
        ["OnSecondary"] = onSecondary,
        ["SecondaryContainer"] = secondaryContainer,
        ["OnSecondaryContainer"] = onSecondaryContainer,
        ["Tertiary"] = tertiary,
        ["OnTertiary"] = onTertiary,
        ["TertiaryContainer"] = tertiaryContainer,
        ["OnTertiaryContainer"] = onTertiaryContainer,
        ["Error"] = error,
        ["OnError"] = onError,
        ["ErrorContainer"] = errorContainer,
        ["OnErrorContainer"] = onErrorContainer,
        ["Surface"] = surface,
        ["OnSurface"] = onSurface,
        ["SurfaceVariant"] = surfaceVariant,
        ["OnSurfaceVariant"] = onSurfaceVariant,
        ["SurfaceTint"] = primary,
        ["SurfaceDim"] = surface,
        ["SurfaceBright"] = surfaceBright,
        ["SurfaceContainerLowest"] = surfaceLowest,
        ["SurfaceContainerLow"] = surfaceLow,
        ["SurfaceContainer"] = surfaceCont,
        ["SurfaceContainerHigh"] = surfaceHigh,
        ["SurfaceContainerHighest"] = surfaceHighest,
        ["Outline"] = outline,
        ["OutlineVariant"] = outlineVariant,
        ["InverseSurface"] = inverseSurface,
        ["InverseOnSurface"] = inverseOnSurface,
        ["InversePrimary"] = inversePrimary,
        ["Scrim"] = "#000000",
        ["Shadow"] = "#000000",
        ["StatusFocus"] = focus,
        ["StatusBreak"] = brk,
        ["StatusAway"] = away,
        ["StatusOffline"] = offline,
        ["OverlaySurface"] = overlaySurface,
        ["OverlayOutline"] = overlayOutline,
    };
}
