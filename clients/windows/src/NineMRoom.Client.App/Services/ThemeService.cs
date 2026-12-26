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
    public static bool CurrentDynamicWallpaper { get; private set; }
    public static string CurrentWallpaperPath { get; private set; } = string.Empty;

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

    public static void Apply(string? themeMode, string? presetId = null, bool dynamicWallpaper = false, string? wallpaperPath = null)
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

        ApplyLive(themeMode, presetId, dynamicWallpaper, wallpaperPath);
    }

    public static void ApplyLive(string? themeMode, string? presetId, bool dynamicWallpaper = false, string? wallpaperPath = null)
    {
        var light = IsLight(themeMode);
        IsCurrentLight = light;
        var preset = NormalizePreset(presetId);
        CurrentPreset = preset;
        CurrentDynamicWallpaper = dynamicWallpaper;
        CurrentWallpaperPath = wallpaperPath ?? string.Empty;
        var tokens = GetPalette(preset, light, dynamicWallpaper, wallpaperPath);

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

        UpdateAmbientBrushes(tokens);
    }

    private static void UpdateAmbientBrushes(IReadOnlyDictionary<string, string> tokens)
    {
        if (_tokenDictionary is null)
        {
            return;
        }

        var gStart = ParseColor(tokens.TryGetValue("AmbientGradStart", out var gs) ? gs : tokens["Surface"]);
        var gMid = ParseColor(tokens.TryGetValue("AmbientGradMid", out var gm) ? gm : tokens["Surface"]);
        var gEnd = ParseColor(tokens.TryGetValue("AmbientGradEnd", out var ge) ? ge : tokens["Surface"]);
        var glowA = ParseColor(tokens.TryGetValue("AmbientGlowA", out var ga) ? ga : "#00000000");
        var glowB = ParseColor(tokens.TryGetValue("AmbientGlowB", out var gb) ? gb : "#00000000");

        if (_tokenDictionary["BrushAmbientLinear"] is LinearGradientBrush lin && !lin.IsFrozen && lin.GradientStops.Count == 3)
        {
            lin.GradientStops[0].Color = gStart;
            lin.GradientStops[1].Color = gMid;
            lin.GradientStops[2].Color = gEnd;
        }
        else
        {
            var brush = new LinearGradientBrush
            {
                StartPoint = new System.Windows.Point(0, 0),
                EndPoint = new System.Windows.Point(1, 1)
            };
            brush.GradientStops.Add(new GradientStop(gStart, 0.0));
            brush.GradientStops.Add(new GradientStop(gMid, 0.55));
            brush.GradientStops.Add(new GradientStop(gEnd, 1.0));
            _tokenDictionary["BrushAmbientLinear"] = brush;
        }

        UpsertRadialGlow("BrushAmbientGlowA", new System.Windows.Point(0.18, 0.20), 0.48, glowA);
        UpsertRadialGlow("BrushAmbientGlowB", new System.Windows.Point(0.82, 0.78), 0.50, glowB);
    }

    private static void UpsertRadialGlow(string key, System.Windows.Point center, double radius, MediaColor color)
    {
        if (_tokenDictionary is null) return;
        var transparent = MediaColor.FromArgb(0, color.R, color.G, color.B);
        if (_tokenDictionary[key] is RadialGradientBrush rad && !rad.IsFrozen && rad.GradientStops.Count == 2)
        {
            rad.GradientStops[0].Color = color;
            rad.GradientStops[1].Color = transparent;
            return;
        }

        var brush = new RadialGradientBrush
        {
            Center = center,
            GradientOrigin = center,
            RadiusX = radius,
            RadiusY = radius
        };
        brush.GradientStops.Add(new GradientStop(color, 0.0));
        brush.GradientStops.Add(new GradientStop(transparent, 1.0));
        _tokenDictionary[key] = brush;
    }

    private static MediaColor ParseColor(string hex) =>
        (MediaColor)MediaColorConverter.ConvertFromString(hex);

    public static OverlayTheme BuildCurrentOverlayTheme()
    {
        var tokens = GetPalette(CurrentPreset, IsCurrentLight, CurrentDynamicWallpaper, CurrentWallpaperPath);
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

    private static IReadOnlyDictionary<string, string> GetPalette(
        string preset,
        bool light,
        bool dynamicWallpaper = false,
        string? wallpaperPath = null)
    {
        if (dynamicWallpaper && !string.IsNullOrWhiteSpace(wallpaperPath))
        {
            var extracted = WallpaperPaletteExtractor.TryBuildPalette(wallpaperPath, light);
            if (extracted is not null)
            {
                return extracted;
            }
        }

        return GeneratedThemePalettes.Get(preset, light);
    }
}
