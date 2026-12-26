package com.ninemroom.app.ui.theme

import android.app.Activity
import android.os.Build
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.dynamicDarkColorScheme
import androidx.compose.material3.dynamicLightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.remember
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalView
import androidx.core.view.WindowCompat
import com.ninemroom.app.data.ThemePreset

val LocalPresetAtmosphere = staticCompositionLocalOf {
    presetAtmosphere(ThemePreset.SAKURA, darkTheme = false)
}

@Composable
fun NineRoomTheme(
    darkTheme: Boolean = isSystemInDarkTheme(),
    dynamicColor: Boolean = false,
    preset: ThemePreset = ThemePreset.SAKURA,
    backgroundImagePath: String = "",
    content: @Composable () -> Unit,
) {
    val context = LocalContext.current
    val view = LocalView.current
    val customSeed = remember(dynamicColor, backgroundImagePath) {
        if (dynamicColor && backgroundImagePath.isNotBlank()) {
            CustomPaletteExtractor.extractSeedColor(backgroundImagePath)
        } else {
            null
        }
    }
    val (scheme, atmosphere) = when {
        dynamicColor && customSeed != null -> {
            CustomPaletteExtractor.buildColorScheme(customSeed, darkTheme) to
                CustomPaletteExtractor.buildAtmosphere(customSeed, darkTheme)
        }
        dynamicColor && Build.VERSION.SDK_INT >= Build.VERSION_CODES.S -> {
            val sysScheme = if (darkTheme) dynamicDarkColorScheme(context) else dynamicLightColorScheme(context)
            sysScheme to CustomPaletteExtractor.buildAtmosphere(sysScheme.primary, darkTheme)
        }
        else -> presetColorScheme(preset, darkTheme) to presetAtmosphere(preset, darkTheme)
    }

    if (!view.isInEditMode) {
        SideEffect {
            val window = (view.context as? Activity)?.window ?: return@SideEffect
            val controller = WindowCompat.getInsetsController(window, view)
            controller.isAppearanceLightStatusBars = !darkTheme
            controller.isAppearanceLightNavigationBars = !darkTheme
        }
    }

    CompositionLocalProvider(LocalPresetAtmosphere provides atmosphere) {
        MaterialTheme(
            colorScheme = scheme,
            typography = NineRoomTypography,
            shapes = NineRoomShapes,
            content = content,
        )
    }
}
