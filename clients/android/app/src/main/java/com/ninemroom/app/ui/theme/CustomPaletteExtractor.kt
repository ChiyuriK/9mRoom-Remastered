package com.ninemroom.app.ui.theme

import android.graphics.Bitmap
import android.graphics.BitmapFactory
import androidx.compose.material3.ColorScheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.toArgb
import java.io.File
import kotlin.math.abs

/**
 * 纯 Kotlin 轻量取色器：从用户设置的自定义主背景图中提取最具活力的主色调，
 * 并生成完整的高对比度 Material 3 明/暗配色方案与配套毛玻璃氛围色。
 */
object CustomPaletteExtractor {

    fun extractSeedColor(imagePath: String): Color? {
        if (imagePath.isBlank()) return null
        val file = File(imagePath)
        if (!file.exists() || !file.isFile) return null
        return runCatching {
            val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
            BitmapFactory.decodeFile(file.absolutePath, bounds)
            val maxDim = maxOf(bounds.outWidth, bounds.outHeight)
            if (maxDim <= 0) return@runCatching null

            val sampleSize = (maxDim / 64).coerceAtLeast(1)
            val opts = BitmapFactory.Options().apply {
                inSampleSize = sampleSize
                inPreferredConfig = Bitmap.Config.RGB_565
            }
            val bmp = BitmapFactory.decodeFile(file.absolutePath, opts) ?: return@runCatching null
            try {
                extractDominantSeed(bmp)
            } finally {
                bmp.recycle()
            }
        }.getOrNull()
    }

    private fun extractDominantSeed(bitmap: Bitmap): Color {
        val buckets = 36 // 每 10° 一个色相桶
        val weights = FloatArray(buckets)
        val hueSum = FloatArray(buckets)
        val satSum = FloatArray(buckets)
        val valSum = FloatArray(buckets)
        val hsv = FloatArray(3)

        var fallbackR = 0L
        var fallbackG = 0L
        var fallbackB = 0L
        var count = 0

        val w = bitmap.width
        val h = bitmap.height
        val stepX = (w / 48).coerceAtLeast(1)
        val stepY = (h / 48).coerceAtLeast(1)

        var y = 0
        while (y < h) {
            var x = 0
            while (x < w) {
                val px = bitmap.getPixel(x, y)
                val r = android.graphics.Color.red(px)
                val g = android.graphics.Color.green(px)
                val b = android.graphics.Color.blue(px)
                fallbackR += r
                fallbackG += g
                fallbackB += b
                count++

                android.graphics.Color.RGBToHSV(r, g, b, hsv)
                val hue = hsv[0]
                val sat = hsv[1]
                val v = hsv[2]

                // 过滤掉接近纯黑/纯白/无彩灰的像素，给饱和度与中亮度更高权重
                if (sat >= 0.14f && v in 0.15f..0.95f) {
                    val midLightnessBonus = 1f - abs(v - 0.62f) * 0.85f
                    val weight = (sat * sat * 2.4f + 0.15f) * midLightnessBonus.coerceAtLeast(0.2f)
                    val idx = ((hue / 10f).toInt().coerceIn(0, buckets - 1))
                    weights[idx] += weight
                    hueSum[idx] += hue * weight
                    satSum[idx] += sat * weight
                    valSum[idx] += v * weight
                }
                x += stepX
            }
            y += stepY
        }

        var bestIdx = -1
        var bestWeight = 0f
        for (i in 0 until buckets) {
            // 聚合相邻桶，避免色相边界切分
            val smoothed = weights[i] +
                0.35f * weights[(i - 1 + buckets) % buckets] +
                0.35f * weights[(i + 1) % buckets]
            if (smoothed > bestWeight && weights[i] > 0f) {
                bestWeight = smoothed
                bestIdx = i
            }
        }

        if (bestIdx >= 0) {
            val wTotal = weights[bestIdx]
            val avgHue = (hueSum[bestIdx] / wTotal).coerceIn(0f, 360f)
            val avgSat = (satSum[bestIdx] / wTotal).coerceIn(0.32f, 0.78f)
            val avgVal = (valSum[bestIdx] / wTotal).coerceIn(0.45f, 0.78f)
            return hsvColor(avgHue, avgSat, avgVal)
        }

        if (count > 0) {
            val avg = android.graphics.Color.rgb(
                (fallbackR / count).toInt(),
                (fallbackG / count).toInt(),
                (fallbackB / count).toInt(),
            )
            android.graphics.Color.colorToHSV(avg, hsv)
            return hsvColor(hsv[0], hsv[1].coerceIn(0.28f, 0.65f), hsv[2].coerceIn(0.45f, 0.72f))
        }
        return Color(0xFFD24B7E)
    }

    fun buildColorScheme(seed: Color, darkTheme: Boolean): ColorScheme {
        val hsv = FloatArray(3)
        android.graphics.Color.colorToHSV(seed.toArgb(), hsv)
        val hue = hsv[0]
        val baseSat = hsv[1].coerceIn(0.35f, 0.76f)
        val tertiaryHue = (hue + 38f) % 360f

        return if (!darkTheme) {
            val primary = hsvColor(hue, (baseSat * 1.05f).coerceIn(0.45f, 0.78f), 0.64f)
            val primaryContainer = hsvColor(hue, (baseSat * 0.24f).coerceIn(0.10f, 0.22f), 0.98f)
            val onPrimaryContainer = hsvColor(hue, (baseSat * 1.1f).coerceIn(0.50f, 0.85f), 0.30f)
            val secondary = hsvColor(hue, (baseSat * 0.48f).coerceIn(0.22f, 0.42f), 0.48f)
            val tertiary = hsvColor(tertiaryHue, (baseSat * 0.85f).coerceIn(0.42f, 0.72f), 0.62f)
            val tertiaryContainer = hsvColor(tertiaryHue, 0.18f, 0.97f)
            val onTertiaryContainer = hsvColor(tertiaryHue, 0.72f, 0.28f)
            val bg = hsvColor(hue, 0.04f, 0.99f)
            val onBg = hsvColor(hue, 0.18f, 0.13f)
            val onSurfaceVar = hsvColor(hue, 0.16f, 0.38f)
            lightColorScheme(
                primary = primary,
                onPrimary = Color.White,
                primaryContainer = primaryContainer,
                onPrimaryContainer = onPrimaryContainer,
                secondary = secondary,
                onSecondary = Color.White,
                secondaryContainer = primaryContainer,
                onSecondaryContainer = onPrimaryContainer,
                tertiary = tertiary,
                onTertiary = Color.White,
                tertiaryContainer = tertiaryContainer,
                onTertiaryContainer = onTertiaryContainer,
                error = Color(0xFFBA1A1A),
                onError = Color.White,
                errorContainer = Color(0xFFFFDAD6),
                onErrorContainer = Color(0xFF410002),
                background = bg,
                onBackground = onBg,
                surface = bg,
                onSurface = onBg,
                surfaceVariant = hsvColor(hue, 0.09f, 0.95f),
                onSurfaceVariant = onSurfaceVar,
                outline = primary.copy(alpha = 0.34f),
                outlineVariant = primary.copy(alpha = 0.16f),
                surfaceContainerLowest = Color.White,
                surfaceContainerLow = hsvColor(hue, 0.05f, 0.98f),
                surfaceContainer = hsvColor(hue, 0.07f, 0.96f),
                surfaceContainerHigh = hsvColor(hue, 0.10f, 0.94f),
                surfaceContainerHighest = hsvColor(hue, 0.13f, 0.91f),
            )
        } else {
            val primary = hsvColor(hue, (baseSat * 0.52f).coerceIn(0.28f, 0.56f), 0.96f)
            val onPrimary = hsvColor(hue, (baseSat * 1.0f).coerceIn(0.45f, 0.80f), 0.24f)
            val onPrimaryContainer = hsvColor(hue, 0.20f, 0.98f)
            val secondary = hsvColor(hue, (baseSat * 0.30f).coerceIn(0.16f, 0.32f), 0.88f)
            val onSecondary = hsvColor(hue, 0.34f, 0.24f)
            val tertiary = hsvColor(tertiaryHue, 0.45f, 0.94f)
            val onTertiary = hsvColor(tertiaryHue, 0.72f, 0.24f)
            val bg = hsvColor(hue, 0.18f, 0.09f)
            val onBg = hsvColor(hue, 0.08f, 0.95f)
            val onSurfaceVar = hsvColor(hue, 0.12f, 0.76f)
            darkColorScheme(
                primary = primary,
                onPrimary = onPrimary,
                primaryContainer = primary.copy(alpha = 0.19f),
                onPrimaryContainer = onPrimaryContainer,
                secondary = secondary,
                onSecondary = onSecondary,
                secondaryContainer = primary.copy(alpha = 0.22f),
                onSecondaryContainer = onPrimaryContainer,
                tertiary = tertiary,
                onTertiary = onTertiary,
                tertiaryContainer = tertiary.copy(alpha = 0.20f),
                onTertiaryContainer = hsvColor(tertiaryHue, 0.24f, 0.96f),
                error = Color(0xFFFFB4AB),
                onError = Color(0xFF690005),
                errorContainer = Color(0xFF93000A),
                onErrorContainer = Color(0xFFFFDAD6),
                background = bg,
                onBackground = onBg,
                surface = bg,
                onSurface = onBg,
                surfaceVariant = hsvColor(hue, 0.16f, 0.18f),
                onSurfaceVariant = onSurfaceVar,
                outline = primary.copy(alpha = 0.36f),
                outlineVariant = primary.copy(alpha = 0.16f),
                surfaceContainerLowest = hsvColor(hue, 0.20f, 0.07f),
                surfaceContainerLow = hsvColor(hue, 0.18f, 0.12f),
                surfaceContainer = hsvColor(hue, 0.17f, 0.15f),
                surfaceContainerHigh = hsvColor(hue, 0.16f, 0.18f),
                surfaceContainerHighest = hsvColor(hue, 0.16f, 0.22f),
            )
        }
    }

    fun buildAtmosphere(seed: Color, darkTheme: Boolean): PresetAtmosphere {
        val hsv = FloatArray(3)
        android.graphics.Color.colorToHSV(seed.toArgb(), hsv)
        val hue = hsv[0]
        val sat = hsv[1].coerceIn(0.32f, 0.74f)
        val companionHue = (hue + 34f) % 360f

        return if (!darkTheme) {
            val primary = hsvColor(hue, (sat * 1.0f).coerceIn(0.45f, 0.76f), 0.64f)
            PresetAtmosphere(
                canvasGlass = hsvColor(hue, 0.03f, 0.995f).copy(alpha = 0.78f),
                railGlass = hsvColor(hue, 0.06f, 0.985f).copy(alpha = 0.84f),
                rowHover = primary.copy(alpha = 0.07f),
                gradStart = hsvColor(hue, 0.06f, 0.99f),
                gradMid = hsvColor(hue, 0.11f, 0.97f),
                gradEnd = hsvColor(companionHue, 0.10f, 0.97f),
                glowA = hsvColor(hue, 0.22f, 0.99f).copy(alpha = 0.78f),
                glowB = hsvColor(companionHue, 0.20f, 0.98f).copy(alpha = 0.72f),
                heat = listOf(
                    hsvColor(hue, 0.08f, 0.94f),
                    hsvColor(hue, 0.24f, 0.95f),
                    hsvColor(hue, 0.42f, 0.90f),
                    hsvColor(hue, 0.58f, 0.80f),
                    hsvColor(hue, 0.72f, 0.66f),
                ),
            )
        } else {
            val primary = hsvColor(hue, (sat * 0.52f).coerceIn(0.28f, 0.56f), 0.95f)
            PresetAtmosphere(
                canvasGlass = hsvColor(hue, 0.18f, 0.11f).copy(alpha = 0.74f),
                railGlass = hsvColor(hue, 0.20f, 0.09f).copy(alpha = 0.84f),
                rowHover = primary.copy(alpha = 0.09f),
                gradStart = hsvColor(hue, 0.26f, 0.11f),
                gradMid = hsvColor(hue, 0.22f, 0.095f),
                gradEnd = hsvColor(companionHue, 0.22f, 0.10f),
                glowA = hsvColor(hue, 0.62f, 0.72f).copy(alpha = 0.30f),
                glowB = hsvColor(companionHue, 0.55f, 0.65f).copy(alpha = 0.24f),
                heat = listOf(
                    hsvColor(hue, 0.16f, 0.18f),
                    hsvColor(hue, 0.48f, 0.35f),
                    hsvColor(hue, 0.56f, 0.54f),
                    hsvColor(hue, 0.58f, 0.74f),
                    hsvColor(hue, 0.48f, 0.94f),
                ),
            )
        }
    }

    private fun hsvColor(hue: Float, sat: Float, value: Float): Color {
        val argb = android.graphics.Color.HSVToColor(
            floatArrayOf(
                ((hue % 360f) + 360f) % 360f,
                sat.coerceIn(0f, 1f),
                value.coerceIn(0f, 1f),
            ),
        )
        return Color(argb)
    }
}
