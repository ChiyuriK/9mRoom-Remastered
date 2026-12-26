using System.IO;
using System.Windows.Media;
using System.Windows.Media.Imaging;
using MediaColor = System.Windows.Media.Color;

namespace NineMRoom.Client.App;

/// <summary>
/// 纯 WPF/C# 壁纸动态取色器（与 Android 端 CustomPaletteExtractor 保持一致算法）：
/// 从用户设置的自定义主背景图中提取最具活力的主色相，生成完整的高对比度明/暗主题 Token 字典。
/// </summary>
internal static class WallpaperPaletteExtractor
{
    private static readonly object CacheLock = new();
    private static string _cachedKey = string.Empty;
    private static IReadOnlyDictionary<string, string>? _cachedPalette;

    public static IReadOnlyDictionary<string, string>? TryBuildPalette(string? imagePath, bool light)
    {
        if (string.IsNullOrWhiteSpace(imagePath) || !File.Exists(imagePath))
        {
            return null;
        }

        var cacheKey = $"{imagePath}|{light}";
        lock (CacheLock)
        {
            if (string.Equals(_cachedKey, cacheKey, StringComparison.OrdinalIgnoreCase) && _cachedPalette is not null)
            {
                return _cachedPalette;
            }
        }

        try
        {
            var seed = ExtractDominantSeed(imagePath);
            if (seed is null)
            {
                return null;
            }

            var palette = BuildTokens(seed.Value, light);
            lock (CacheLock)
            {
                _cachedKey = cacheKey;
                _cachedPalette = palette;
            }

            return palette;
        }
        catch (Exception ex)
        {
            LogService.Write($"wallpaper palette extract failed: {ex.Message}");
            return null;
        }
    }

    private static MediaColor? ExtractDominantSeed(string imagePath)
    {
        using var stream = File.OpenRead(imagePath);
        var decoder = BitmapDecoder.Create(
            stream,
            BitmapCreateOptions.IgnoreColorProfile,
            BitmapCacheOption.OnLoad);
        var frame = decoder.Frames[0];
        if (frame.PixelWidth <= 0 || frame.PixelHeight <= 0)
        {
            return null;
        }

        var maxDim = Math.Max(frame.PixelWidth, frame.PixelHeight);
        var scale = maxDim > 64 ? 64.0 / maxDim : 1.0;
        BitmapSource source = scale < 1.0
            ? new TransformedBitmap(frame, new ScaleTransform(scale, scale))
            : frame;
        if (source.Format != PixelFormats.Bgra32)
        {
            source = new FormatConvertedBitmap(source, PixelFormats.Bgra32, null, 0);
        }

        var width = source.PixelWidth;
        var height = source.PixelHeight;
        var stride = width * 4;
        var pixels = new byte[height * stride];
        source.CopyPixels(pixels, stride, 0);

        const int buckets = 36;
        var weights = new double[buckets];
        var hueSum = new double[buckets];
        var satSum = new double[buckets];
        var valSum = new double[buckets];

        long sumR = 0, sumG = 0, sumB = 0, count = 0;

        for (var y = 0; y < height; y++)
        {
            var rowOffset = y * stride;
            for (var x = 0; x < width; x++)
            {
                var idx = rowOffset + x * 4;
                var b = pixels[idx];
                var g = pixels[idx + 1];
                var r = pixels[idx + 2];
                var a = pixels[idx + 3];
                if (a < 128) continue;

                sumR += r;
                sumG += g;
                sumB += b;
                count++;

                RgbToHsv(r, g, b, out var h, out var s, out var v);
                if (s >= 0.14 && v is >= 0.15 and <= 0.95)
                {
                    var midBonus = Math.Max(0.2, 1.0 - Math.Abs(v - 0.62) * 0.85);
                    var weight = (s * s * 2.4 + 0.15) * midBonus;
                    var bucket = Math.Clamp((int)(h / 10.0), 0, buckets - 1);
                    weights[bucket] += weight;
                    hueSum[bucket] += h * weight;
                    satSum[bucket] += s * weight;
                    valSum[bucket] += v * weight;
                }
            }
        }

        var bestIdx = -1;
        var bestWeight = 0.0;
        for (var i = 0; i < buckets; i++)
        {
            var smoothed = weights[i] +
                           0.35 * weights[(i - 1 + buckets) % buckets] +
                           0.35 * weights[(i + 1) % buckets];
            if (smoothed > bestWeight && weights[i] > 0)
            {
                bestWeight = smoothed;
                bestIdx = i;
            }
        }

        if (bestIdx >= 0)
        {
            var wTotal = weights[bestIdx];
            var avgH = Math.Clamp(hueSum[bestIdx] / wTotal, 0, 360);
            var avgS = Math.Clamp(satSum[bestIdx] / wTotal, 0.32, 0.78);
            var avgV = Math.Clamp(valSum[bestIdx] / wTotal, 0.45, 0.78);
            return HsvToColor(avgH, avgS, avgV);
        }

        if (count > 0)
        {
            RgbToHsv((byte)(sumR / count), (byte)(sumG / count), (byte)(sumB / count), out var fh, out var fs, out var fv);
            return HsvToColor(fh, Math.Clamp(fs, 0.28, 0.65), Math.Clamp(fv, 0.45, 0.72));
        }

        return MediaColor.FromRgb(0xD2, 0x4B, 0x7E);
    }

    private static Dictionary<string, string> BuildTokens(MediaColor seed, bool light)
    {
        RgbToHsv(seed.R, seed.G, seed.B, out var hue, out var rawSat, out _);
        var baseSat = Math.Clamp(rawSat, 0.35, 0.76);
        var tertiaryHue = (hue + 38.0) % 360.0;
        var companionHue = (hue + 34.0) % 360.0;

        if (light)
        {
            var primary = HsvToColor(hue, Math.Clamp(baseSat * 1.05, 0.45, 0.78), 0.64);
            var primaryContainer = HsvToColor(hue, Math.Clamp(baseSat * 0.24, 0.10, 0.22), 0.98);
            var onPrimaryContainer = HsvToColor(hue, Math.Clamp(baseSat * 1.1, 0.50, 0.85), 0.30);
            var secondary = HsvToColor(hue, Math.Clamp(baseSat * 0.48, 0.22, 0.42), 0.48);
            var tertiary = HsvToColor(tertiaryHue, Math.Clamp(baseSat * 0.85, 0.42, 0.72), 0.62);
            var tertiaryContainer = HsvToColor(tertiaryHue, 0.18, 0.97);
            var onTertiaryContainer = HsvToColor(tertiaryHue, 0.72, 0.28);
            var surface = HsvToColor(hue, 0.04, 0.99);
            var onSurface = HsvToColor(hue, 0.18, 0.13);
            var onSurfaceVariant = HsvToColor(hue, 0.16, 0.38);

            return new Dictionary<string, string>
            {
                ["Primary"] = Hex(primary),
                ["OnPrimary"] = "#FFFFFF",
                ["PrimaryContainer"] = Hex(primaryContainer),
                ["OnPrimaryContainer"] = Hex(onPrimaryContainer),
                ["Secondary"] = Hex(secondary),
                ["OnSecondary"] = "#FFFFFF",
                ["SecondaryContainer"] = Hex(primaryContainer),
                ["OnSecondaryContainer"] = Hex(onPrimaryContainer),
                ["Tertiary"] = Hex(tertiary),
                ["OnTertiary"] = "#FFFFFF",
                ["TertiaryContainer"] = Hex(tertiaryContainer),
                ["OnTertiaryContainer"] = Hex(onTertiaryContainer),
                ["Error"] = "#BA1A1A",
                ["OnError"] = "#FFFFFF",
                ["ErrorContainer"] = "#FFDAD6",
                ["OnErrorContainer"] = "#410002",
                ["Surface"] = Hex(surface),
                ["OnSurface"] = Hex(onSurface),
                ["SurfaceVariant"] = Hex(HsvToColor(hue, 0.09, 0.95)),
                ["OnSurfaceVariant"] = Hex(onSurfaceVariant),
                ["SurfaceTint"] = Hex(primary),
                ["SurfaceDim"] = Hex(HsvToColor(hue, 0.10, 0.92)),
                ["SurfaceBright"] = "#FFFFFF",
                ["SurfaceContainerLowest"] = "#FFFFFF",
                ["SurfaceContainerLow"] = Hex(HsvToColor(hue, 0.05, 0.98)),
                ["SurfaceContainer"] = Hex(HsvToColor(hue, 0.07, 0.96)),
                ["SurfaceContainerHigh"] = Hex(HsvToColor(hue, 0.10, 0.94)),
                ["SurfaceContainerHighest"] = Hex(HsvToColor(hue, 0.13, 0.91)),
                ["Outline"] = HexAlpha(0x55, primary),
                ["OutlineVariant"] = HexAlpha(0x28, primary),
                ["InverseSurface"] = Hex(HsvToColor(hue, 0.18, 0.16)),
                ["InverseOnSurface"] = Hex(HsvToColor(hue, 0.05, 0.97)),
                ["InversePrimary"] = Hex(HsvToColor(hue, Math.Clamp(baseSat * 0.52, 0.28, 0.56), 0.96)),
                ["Scrim"] = "#000000",
                ["Shadow"] = "#000000",
                ["CanvasGlass"] = HexAlpha(0xC6, HsvToColor(hue, 0.03, 0.995)),
                ["RailGlass"] = HexAlpha(0xD6, HsvToColor(hue, 0.06, 0.985)),
                ["RowHover"] = HexAlpha(0x12, primary),
                ["AmbientGradStart"] = Hex(HsvToColor(hue, 0.06, 0.99)),
                ["AmbientGradMid"] = Hex(HsvToColor(hue, 0.11, 0.97)),
                ["AmbientGradEnd"] = Hex(HsvToColor(companionHue, 0.10, 0.97)),
                ["AmbientGlowA"] = HexAlpha(0xC6, HsvToColor(hue, 0.22, 0.99)),
                ["AmbientGlowB"] = HexAlpha(0xB8, HsvToColor(companionHue, 0.20, 0.98)),
                ["Heat0"] = Hex(HsvToColor(hue, 0.08, 0.94)),
                ["Heat1"] = Hex(HsvToColor(hue, 0.24, 0.95)),
                ["Heat2"] = Hex(HsvToColor(hue, 0.42, 0.90)),
                ["Heat3"] = Hex(HsvToColor(hue, 0.58, 0.80)),
                ["Heat4"] = Hex(HsvToColor(hue, 0.72, 0.66)),
                ["StatusFocus"] = "#2E8B57",
                ["StatusBreak"] = "#B86A14",
                ["StatusAway"] = Hex(onSurfaceVariant),
                ["StatusOffline"] = "#8E8A90",
                ["OverlaySurface"] = HexAlpha(0xE8, HsvToColor(hue, 0.05, 0.98)),
                ["OverlayOutline"] = HexAlpha(0x4D, primary),
            };
        }
        else
        {
            var primary = HsvToColor(hue, Math.Clamp(baseSat * 0.52, 0.28, 0.56), 0.96);
            var onPrimary = HsvToColor(hue, Math.Clamp(baseSat * 1.0, 0.45, 0.80), 0.24);
            var onPrimaryContainer = HsvToColor(hue, 0.20, 0.98);
            var secondary = HsvToColor(hue, Math.Clamp(baseSat * 0.30, 0.16, 0.32), 0.88);
            var onSecondary = HsvToColor(hue, 0.34, 0.24);
            var tertiary = HsvToColor(tertiaryHue, 0.45, 0.94);
            var onTertiary = HsvToColor(tertiaryHue, 0.72, 0.24);
            var surface = HsvToColor(hue, 0.18, 0.09);
            var onSurface = HsvToColor(hue, 0.08, 0.95);
            var onSurfaceVariant = HsvToColor(hue, 0.12, 0.76);

            return new Dictionary<string, string>
            {
                ["Primary"] = Hex(primary),
                ["OnPrimary"] = Hex(onPrimary),
                ["PrimaryContainer"] = HexAlpha(0x30, primary),
                ["OnPrimaryContainer"] = Hex(onPrimaryContainer),
                ["Secondary"] = Hex(secondary),
                ["OnSecondary"] = Hex(onSecondary),
                ["SecondaryContainer"] = HexAlpha(0x38, primary),
                ["OnSecondaryContainer"] = Hex(onPrimaryContainer),
                ["Tertiary"] = Hex(tertiary),
                ["OnTertiary"] = Hex(onTertiary),
                ["TertiaryContainer"] = HexAlpha(0x33, tertiary),
                ["OnTertiaryContainer"] = Hex(HsvToColor(tertiaryHue, 0.24, 0.96)),
                ["Error"] = "#FFB4AB",
                ["OnError"] = "#690005",
                ["ErrorContainer"] = "#93000A",
                ["OnErrorContainer"] = "#FFDAD6",
                ["Surface"] = Hex(surface),
                ["OnSurface"] = Hex(onSurface),
                ["SurfaceVariant"] = Hex(HsvToColor(hue, 0.16, 0.18)),
                ["OnSurfaceVariant"] = Hex(onSurfaceVariant),
                ["SurfaceTint"] = Hex(primary),
                ["SurfaceDim"] = Hex(HsvToColor(hue, 0.20, 0.08)),
                ["SurfaceBright"] = Hex(HsvToColor(hue, 0.16, 0.24)),
                ["SurfaceContainerLowest"] = Hex(HsvToColor(hue, 0.20, 0.07)),
                ["SurfaceContainerLow"] = Hex(HsvToColor(hue, 0.18, 0.12)),
                ["SurfaceContainer"] = Hex(HsvToColor(hue, 0.17, 0.15)),
                ["SurfaceContainerHigh"] = Hex(HsvToColor(hue, 0.16, 0.18)),
                ["SurfaceContainerHighest"] = Hex(HsvToColor(hue, 0.16, 0.22)),
                ["Outline"] = HexAlpha(0x59, primary),
                ["OutlineVariant"] = HexAlpha(0x26, primary),
                ["InverseSurface"] = Hex(onSurface),
                ["InverseOnSurface"] = Hex(HsvToColor(hue, 0.18, 0.14)),
                ["InversePrimary"] = Hex(HsvToColor(hue, Math.Clamp(baseSat * 1.05, 0.45, 0.78), 0.64)),
                ["Scrim"] = "#000000",
                ["Shadow"] = "#000000",
                ["CanvasGlass"] = HexAlpha(0xBC, HsvToColor(hue, 0.18, 0.11)),
                ["RailGlass"] = HexAlpha(0xD4, HsvToColor(hue, 0.20, 0.09)),
                ["RowHover"] = HexAlpha(0x16, primary),
                ["AmbientGradStart"] = Hex(HsvToColor(hue, 0.26, 0.11)),
                ["AmbientGradMid"] = Hex(HsvToColor(hue, 0.22, 0.095)),
                ["AmbientGradEnd"] = Hex(HsvToColor(companionHue, 0.22, 0.10)),
                ["AmbientGlowA"] = HexAlpha(0x4D, HsvToColor(hue, 0.62, 0.72)),
                ["AmbientGlowB"] = HexAlpha(0x3D, HsvToColor(companionHue, 0.55, 0.65)),
                ["Heat0"] = Hex(HsvToColor(hue, 0.16, 0.18)),
                ["Heat1"] = Hex(HsvToColor(hue, 0.48, 0.35)),
                ["Heat2"] = Hex(HsvToColor(hue, 0.56, 0.54)),
                ["Heat3"] = Hex(HsvToColor(hue, 0.58, 0.74)),
                ["Heat4"] = Hex(HsvToColor(hue, 0.48, 0.94)),
                ["StatusFocus"] = "#8AD8B0",
                ["StatusBreak"] = "#F5C989",
                ["StatusAway"] = Hex(onSurfaceVariant),
                ["StatusOffline"] = "#8E8A90",
                ["OverlaySurface"] = HexAlpha(0xE2, HsvToColor(hue, 0.18, 0.11)),
                ["OverlayOutline"] = HexAlpha(0x3D, primary),
            };
        }
    }

    private static string Hex(MediaColor c) => $"#{c.R:X2}{c.G:X2}{c.B:X2}";
    private static string HexAlpha(byte a, MediaColor c) => $"#{a:X2}{c.R:X2}{c.G:X2}{c.B:X2}";

    private static void RgbToHsv(byte rByte, byte gByte, byte bByte, out double h, out double s, out double v)
    {
        var r = rByte / 255.0;
        var g = gByte / 255.0;
        var b = bByte / 255.0;
        var max = Math.Max(r, Math.Max(g, b));
        var min = Math.Min(r, Math.Min(g, b));
        var delta = max - min;
        v = max;
        s = max <= 0 ? 0 : delta / max;

        if (delta <= 1e-6)
        {
            h = 0;
        }
        else if (Math.Abs(max - r) < 1e-6)
        {
            h = 60.0 * (((g - b) / delta) % 6.0);
        }
        else if (Math.Abs(max - g) < 1e-6)
        {
            h = 60.0 * ((b - r) / delta + 2.0);
        }
        else
        {
            h = 60.0 * ((r - g) / delta + 4.0);
        }

        if (h < 0) h += 360.0;
    }

    private static MediaColor HsvToColor(double h, double s, double v)
    {
        h = ((h % 360.0) + 360.0) % 360.0;
        s = Math.Clamp(s, 0.0, 1.0);
        v = Math.Clamp(v, 0.0, 1.0);
        var c = v * s;
        var x = c * (1.0 - Math.Abs((h / 60.0) % 2.0 - 1.0));
        var m = v - c;
        double r1, g1, b1;
        if (h < 60) { r1 = c; g1 = x; b1 = 0; }
        else if (h < 120) { r1 = x; g1 = c; b1 = 0; }
        else if (h < 180) { r1 = 0; g1 = c; b1 = x; }
        else if (h < 240) { r1 = 0; g1 = x; b1 = c; }
        else if (h < 300) { r1 = x; g1 = 0; b1 = c; }
        else { r1 = c; g1 = 0; b1 = x; }
        return MediaColor.FromRgb(
            (byte)Math.Round((r1 + m) * 255.0),
            (byte)Math.Round((g1 + m) * 255.0),
            (byte)Math.Round((b1 + m) * 255.0));
    }
}
