package com.ninemroom.app

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import com.ninemroom.app.data.AppSettings
import com.ninemroom.app.data.ThemeMode
import com.ninemroom.app.data.ThemePreset
import com.ninemroom.app.ui.NineRoomApp
import com.ninemroom.app.ui.theme.NineRoomTheme

open class MainActivity : ComponentActivity() {
    override fun onResume() {
        super.onResume()
        (application as? NineRoomApplication)?.roomController?.let { controller ->
            controller.onAppForegrounded()
            controller.refreshOverlay()
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        setContent {
            val settings = remember { AppSettings(applicationContext) }
            var dynamicColor by rememberSaveable { mutableStateOf(settings.dynamicColor) }
            var themeMode by rememberSaveable { mutableStateOf(settings.themeMode) }
            var themePreset by rememberSaveable { mutableStateOf(settings.themePreset) }
            var backgroundImagePath by rememberSaveable { mutableStateOf(settings.backgroundImagePath) }
            val darkTheme = when (themeMode) {
                ThemeMode.SYSTEM -> isSystemInDarkTheme()
                ThemeMode.LIGHT -> false
                ThemeMode.DARK -> true
            }
            NineRoomTheme(
                darkTheme = darkTheme,
                dynamicColor = dynamicColor,
                preset = themePreset,
                backgroundImagePath = backgroundImagePath,
            ) {
                NineRoomApp(
                    dynamicColor = dynamicColor,
                    themeMode = themeMode,
                    themePreset = themePreset,
                    backgroundImagePath = backgroundImagePath,
                    onBackgroundImagePathChange = { path ->
                        settings.backgroundImagePath = path
                        backgroundImagePath = path
                    },
                    onThemeModeChange = {
                        settings.themeMode = it
                        themeMode = it
                    },
                    onThemePresetChange = {
                        settings.themePreset = it
                        themePreset = it
                        if (dynamicColor) {
                            settings.dynamicColor = false
                            dynamicColor = false
                        }
                    },
                    onDynamicColorChange = {
                        settings.dynamicColor = it
                        dynamicColor = it
                    },
                )
            }
        }
    }
}
