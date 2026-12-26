using System.Text;
using System.Windows;
using System.Windows.Media;
using System.Windows.Media.Imaging;

namespace NineMRoom.Client.App;

/// <summary>
/// 纯托管 ISO/IEC 18004 QR Code 编码器（字节模式，纠错等级 L，支持版本 1–12，最高 367 UTF-8 字节）。
/// 零外部依赖，直接生成高对比度 WPF WriteableBitmap。
/// </summary>
public static class QrCodeEncoder
{
    private readonly record struct VersionSpec(
        int Version,
        int Size,
        int EcPerBlock,
        int G1Blocks,
        int G1Data,
        int G2Blocks,
        int G2Data,
        int[] AlignCenters)
    {
        public int TotalDataCodewords => G1Blocks * G1Data + G2Blocks * G2Data;
    }

    private static readonly VersionSpec[] Specs =
    {
        new(1, 21, 7, 1, 19, 0, 0, Array.Empty<int>()),
        new(2, 25, 10, 1, 34, 0, 0, new[] { 6, 18 }),
        new(3, 29, 15, 1, 55, 0, 0, new[] { 6, 22 }),
        new(4, 33, 20, 1, 80, 0, 0, new[] { 6, 26 }),
        new(5, 37, 26, 1, 108, 0, 0, new[] { 6, 30 }),
        new(6, 41, 18, 2, 68, 0, 0, new[] { 6, 34 }),
        new(7, 45, 20, 2, 78, 0, 0, new[] { 6, 22, 38 }),
        new(8, 49, 24, 2, 97, 0, 0, new[] { 6, 24, 42 }),
        new(9, 53, 30, 2, 116, 0, 0, new[] { 6, 26, 46 }),
        new(10, 57, 18, 2, 68, 2, 69, new[] { 6, 28, 50 }),
        new(11, 61, 20, 4, 81, 0, 0, new[] { 6, 30, 54 }),
        new(12, 65, 24, 2, 92, 2, 93, new[] { 6, 32, 58 }),
    };

    private static readonly byte[] GfExp = new byte[512];
    private static readonly byte[] GfLog = new byte[256];

    static QrCodeEncoder()
    {
        var x = 1;
        for (var i = 0; i < 255; i++)
        {
            GfExp[i] = (byte)x;
            GfLog[x] = (byte)i;
            x <<= 1;
            if ((x & 0x100) != 0)
            {
                x ^= 0x11D;
            }
        }
        for (var i = 255; i < 512; i++)
        {
            GfExp[i] = GfExp[i - 255];
        }
    }

    public static bool[,] Encode(string text)
    {
        var bytes = Encoding.UTF8.GetBytes(text ?? string.Empty);
        VersionSpec? chosen = null;
        foreach (var spec in Specs)
        {
            var countBits = spec.Version <= 9 ? 8 : 16;
            var capacityBits = spec.TotalDataCodewords * 8;
            if (4 + countBits + bytes.Length * 8 <= capacityBits)
            {
                chosen = spec;
                break;
            }
        }

        if (chosen is null)
        {
            throw new ArgumentException("二维码内容过长");
        }

        var v = chosen.Value;
        var dataCodewords = BuildDataCodewords(bytes, v);
        var finalCodewords = InterleaveBlocks(dataCodewords, v);

        var size = v.Size;
        var modules = new bool[size, size];
        var isFunction = new bool[size, size];

        DrawFunctionPatterns(modules, isFunction, v);
        DrawCodewords(modules, isFunction, finalCodewords, size);

        var bestMask = 0;
        var bestPenalty = int.MaxValue;
        bool[,]? bestMatrix = null;

        for (var mask = 0; mask < 8; mask++)
        {
            var candidate = (bool[,])modules.Clone();
            ApplyMask(candidate, isFunction, size, mask);
            DrawFormatBits(candidate, size, mask);
            var penalty = ComputePenalty(candidate, size);
            if (penalty < bestPenalty)
            {
                bestPenalty = penalty;
                bestMask = mask;
                bestMatrix = candidate;
            }
        }

        _ = bestMask;
        return bestMatrix!;
    }

    public static BitmapSource RenderBitmap(string text, int pixelSize = 260, int quietZone = 4)
    {
        var matrix = Encode(text);
        var dim = matrix.GetLength(0);
        var totalModules = dim + quietZone * 2;
        var scale = Math.Max(2, pixelSize / totalModules);
        var imgSize = totalModules * scale;

        var stride = imgSize * 4;
        var pixels = new byte[stride * imgSize];
        // 全部先填纯白（BGRA）
        Array.Fill(pixels, (byte)255);

        for (var r = 0; r < dim; r++)
        {
            for (var c = 0; c < dim; c++)
            {
                if (!matrix[r, c]) continue;
                var y0 = (r + quietZone) * scale;
                var x0 = (c + quietZone) * scale;
                for (var dy = 0; dy < scale; dy++)
                {
                    var rowOffset = (y0 + dy) * stride + x0 * 4;
                    for (var dx = 0; dx < scale; dx++)
                    {
                        var idx = rowOffset + dx * 4;
                        pixels[idx] = 18;
                        pixels[idx + 1] = 18;
                        pixels[idx + 2] = 22;
                        pixels[idx + 3] = 255;
                    }
                }
            }
        }

        var bmp = new WriteableBitmap(imgSize, imgSize, 96, 96, PixelFormats.Bgra32, null);
        bmp.WritePixels(new Int32Rect(0, 0, imgSize, imgSize), pixels, stride, 0);
        bmp.Freeze();
        return bmp;
    }

    private static byte[] BuildDataCodewords(byte[] data, VersionSpec spec)
    {
        var bits = new List<bool>(spec.TotalDataCodewords * 8);
        AppendBits(bits, 0b0100, 4); // Byte mode
        AppendBits(bits, data.Length, spec.Version <= 9 ? 8 : 16);
        foreach (var b in data)
        {
            AppendBits(bits, b, 8);
        }

        var capBits = spec.TotalDataCodewords * 8;
        var term = Math.Min(4, capBits - bits.Count);
        AppendBits(bits, 0, term);
        while (bits.Count % 8 != 0)
        {
            bits.Add(false);
        }

        var codewords = new List<byte>(spec.TotalDataCodewords);
        for (var i = 0; i < bits.Count; i += 8)
        {
            var val = 0;
            for (var b = 0; b < 8; b++)
            {
                val = (val << 1) | (bits[i + b] ? 1 : 0);
            }
            codewords.Add((byte)val);
        }

        var padIndex = 0;
        byte[] pads = { 0xEC, 0x11 };
        while (codewords.Count < spec.TotalDataCodewords)
        {
            codewords.Add(pads[padIndex++ & 1]);
        }

        return codewords.ToArray();
    }

    private static void AppendBits(List<bool> bits, int value, int length)
    {
        for (var i = length - 1; i >= 0; i--)
        {
            bits.Add(((value >> i) & 1) != 0);
        }
    }

    private static byte[] InterleaveBlocks(byte[] data, VersionSpec spec)
    {
        var blocks = new List<(byte[] Data, byte[] Ec)>();
        var gen = BuildRsGenerator(spec.EcPerBlock);
        var offset = 0;

        for (var i = 0; i < spec.G1Blocks; i++)
        {
            var blockData = data.AsSpan(offset, spec.G1Data).ToArray();
            offset += spec.G1Data;
            blocks.Add((blockData, ComputeRsEc(blockData, gen)));
        }

        for (var i = 0; i < spec.G2Blocks; i++)
        {
            var blockData = data.AsSpan(offset, spec.G2Data).ToArray();
            offset += spec.G2Data;
            blocks.Add((blockData, ComputeRsEc(blockData, gen)));
        }

        var maxDataLen = Math.Max(spec.G1Data, spec.G2Data);
        var result = new List<byte>(spec.TotalDataCodewords + blocks.Count * spec.EcPerBlock);
        for (var i = 0; i < maxDataLen; i++)
        {
            foreach (var b in blocks)
            {
                if (i < b.Data.Length) result.Add(b.Data[i]);
            }
        }
        for (var i = 0; i < spec.EcPerBlock; i++)
        {
            foreach (var b in blocks)
            {
                result.Add(b.Ec[i]);
            }
        }
        return result.ToArray();
    }

    private static byte[] BuildRsGenerator(int degree)
    {
        var poly = new byte[] { 1 };
        for (var i = 0; i < degree; i++)
        {
            var next = new byte[poly.Length + 1];
            var root = GfExp[i];
            for (var j = 0; j < poly.Length; j++)
            {
                next[j] ^= poly[j];
                next[j + 1] ^= GfMul(poly[j], root);
            }
            poly = next;
        }
        return poly;
    }

    private static byte[] ComputeRsEc(byte[] data, byte[] gen)
    {
        var ecLen = gen.Length - 1;
        var rem = new byte[ecLen];
        foreach (var b in data)
        {
            var factor = (byte)(b ^ rem[0]);
            Array.Copy(rem, 1, rem, 0, ecLen - 1);
            rem[ecLen - 1] = 0;
            for (var i = 0; i < ecLen; i++)
            {
                rem[i] ^= GfMul(gen[i + 1], factor);
            }
        }
        return rem;
    }

    private static byte GfMul(byte a, byte b) =>
        (a == 0 || b == 0) ? (byte)0 : GfExp[GfLog[a] + GfLog[b]];

    private static void DrawFunctionPatterns(bool[,] m, bool[,] f, VersionSpec spec)
    {
        var size = spec.Size;

        // 定位图案（左上、右上、左下）及分隔符
        DrawFinder(m, f, 0, 0, size);
        DrawFinder(m, f, 0, size - 7, size);
        DrawFinder(m, f, size - 7, 0, size);

        // 时序图案
        for (var i = 8; i < size - 8; i++)
        {
            var dark = (i & 1) == 0;
            SetFunc(m, f, 6, i, dark);
            SetFunc(m, f, i, 6, dark);
        }

        // 校正图案
        var centers = spec.AlignCenters;
        for (var i = 0; i < centers.Length; i++)
        {
            for (var j = 0; j < centers.Length; j++)
            {
                if ((i == 0 && j == 0) ||
                    (i == 0 && j == centers.Length - 1) ||
                    (i == centers.Length - 1 && j == 0))
                {
                    continue;
                }
                DrawAlignment(m, f, centers[i], centers[j]);
            }
        }

        // 固定暗模块
        SetFunc(m, f, size - 8, 8, true);

        // 预留格式信息区
        for (var i = 0; i <= 8; i++)
        {
            if (i != 6)
            {
                f[8, i] = true;
                f[i, 8] = true;
            }
        }
        for (var i = 0; i < 8; i++)
        {
            f[8, size - 1 - i] = true;
            if (i < 7) f[size - 1 - i, 8] = true;
        }

        // 版本信息（Version >= 7）
        if (spec.Version >= 7)
        {
            var verBits = ComputeVersionBits(spec.Version);
            for (var i = 0; i < 18; i++)
            {
                var bit = ((verBits >> i) & 1) != 0;
                var a = size - 11 + (i % 3);
                var b = i / 3;
                SetFunc(m, f, a, b, bit);
                SetFunc(m, f, b, a, bit);
            }
        }
    }

    private static void DrawFinder(bool[,] m, bool[,] f, int row, int col, int size)
    {
        for (var dr = -1; dr <= 7; dr++)
        {
            for (var dc = -1; dc <= 7; dc++)
            {
                var r = row + dr;
                var c = col + dc;
                if (r < 0 || r >= size || c < 0 || c >= size) continue;
                var inBorder = dr == 0 || dr == 6 || dc == 0 || dc == 6;
                var inCenter = dr >= 2 && dr <= 4 && dc >= 2 && dc <= 4;
                var inFinder = dr >= 0 && dr <= 6 && dc >= 0 && dc <= 6;
                SetFunc(m, f, r, c, inFinder && (inBorder || inCenter));
            }
        }
    }

    private static void DrawAlignment(bool[,] m, bool[,] f, int centerR, int centerC)
    {
        for (var dr = -2; dr <= 2; dr++)
        {
            for (var dc = -2; dc <= 2; dc++)
            {
                var dist = Math.Max(Math.Abs(dr), Math.Abs(dc));
                SetFunc(m, f, centerR + dr, centerC + dc, dist != 1);
            }
        }
    }

    private static void SetFunc(bool[,] m, bool[,] f, int r, int c, bool dark)
    {
        m[r, c] = dark;
        f[r, c] = true;
    }

    private static void DrawCodewords(bool[,] m, bool[,] f, byte[] codewords, int size)
    {
        var bitIdx = 0;
        var totalBits = codewords.Length * 8;
        var upward = true;

        for (var right = size - 1; right >= 1; right -= 2)
        {
            if (right == 6) right = 5;
            for (var step = 0; step < size; step++)
            {
                var r = upward ? (size - 1 - step) : step;
                for (var dx = 0; dx < 2; dx++)
                {
                    var c = right - dx;
                    if (f[r, c]) continue;
                    var dark = false;
                    if (bitIdx < totalBits)
                    {
                        dark = ((codewords[bitIdx >> 3] >> (7 - (bitIdx & 7))) & 1) != 0;
                        bitIdx++;
                    }
                    m[r, c] = dark;
                }
            }
            upward = !upward;
        }
    }

    private static void ApplyMask(bool[,] m, bool[,] f, int size, int mask)
    {
        for (var r = 0; r < size; r++)
        {
            for (var c = 0; c < size; c++)
            {
                if (f[r, c]) continue;
                var invert = mask switch
                {
                    0 => ((r + c) & 1) == 0,
                    1 => (r & 1) == 0,
                    2 => c % 3 == 0,
                    3 => (r + c) % 3 == 0,
                    4 => ((r / 2 + c / 3) & 1) == 0,
                    5 => (r * c) % 2 + (r * c) % 3 == 0,
                    6 => (((r * c) % 2 + (r * c) % 3) & 1) == 0,
                    7 => (((r + c) % 2 + (r * c) % 3) & 1) == 0,
                    _ => false
                };
                if (invert) m[r, c] = !m[r, c];
            }
        }
    }

    private static void DrawFormatBits(bool[,] m, int size, int mask)
    {
        // ECC Level L = 01
        var data = (0b01 << 3) | mask;
        var rem = data;
        for (var i = 0; i < 10; i++)
        {
            rem = (rem << 1) ^ (((rem >> 9) & 1) * 0x537);
        }
        var bits = ((data << 10) | rem) ^ 0x5412;

        // 左上角周围
        for (var i = 0; i <= 5; i++) m[8, i] = ((bits >> (14 - i)) & 1) != 0;
        m[8, 7] = ((bits >> 8) & 1) != 0;
        m[8, 8] = ((bits >> 7) & 1) != 0;
        m[7, 8] = ((bits >> 6) & 1) != 0;
        for (var i = 0; i <= 5; i++) m[5 - i, 8] = ((bits >> (5 - i)) & 1) != 0;

        // 左下角 + 右上角
        for (var i = 0; i < 7; i++) m[size - 1 - i, 8] = ((bits >> (14 - i)) & 1) != 0;
        for (var i = 0; i < 8; i++) m[8, size - 8 + i] = ((bits >> (7 - i)) & 1) != 0;
    }

    private static int ComputeVersionBits(int version)
    {
        var rem = version;
        for (var i = 0; i < 12; i++)
        {
            rem = (rem << 1) ^ (((rem >> 11) & 1) * 0x1F25);
        }
        return (version << 12) | rem;
    }

    private static int ComputePenalty(bool[,] m, int size)
    {
        var score = 0;
        // 规则 1：同色连续 5+
        for (var r = 0; r < size; r++)
        {
            var runLen = 1;
            for (var c = 1; c < size; c++)
            {
                if (m[r, c] == m[r, c - 1])
                {
                    runLen++;
                    if (runLen == 5) score += 3;
                    else if (runLen > 5) score += 1;
                }
                else runLen = 1;
            }
        }
        for (var c = 0; c < size; c++)
        {
            var runLen = 1;
            for (var r = 1; r < size; r++)
            {
                if (m[r, c] == m[r - 1, c])
                {
                    runLen++;
                    if (runLen == 5) score += 3;
                    else if (runLen > 5) score += 1;
                }
                else runLen = 1;
            }
        }
        // 规则 2：2x2 同色块
        for (var r = 0; r < size - 1; r++)
        {
            for (var c = 0; c < size - 1; c++)
            {
                var color = m[r, c];
                if (m[r, c + 1] == color && m[r + 1, c] == color && m[r + 1, c + 1] == color)
                {
                    score += 3;
                }
            }
        }
        // 规则 4：暗模块比例
        var darkCount = 0;
        for (var r = 0; r < size; r++)
            for (var c = 0; c < size; c++)
                if (m[r, c]) darkCount++;
        var total = size * size;
        var k = Math.Abs(darkCount * 20 - total * 10) / total;
        score += k * 10;
        return score;
    }
}
