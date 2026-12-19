package com.ninemroom.app.data

import android.content.ComponentName
import android.content.Context
import android.content.pm.PackageManager

enum class AppIconVariant(val id: String, val label: String, val subtitle: String) {
    STANDARD("standard", "琉璃樱粉", "标准版图标"),
    MIYU("miyu", "朔月美游", "特别版图标"),
    ;

    companion object {
        fun fromId(id: String?): AppIconVariant =
            entries.firstOrNull { it.id.equals(id, ignoreCase = true) } ?: STANDARD
    }
}

object AppIconSwitcher {
    private const val ALIAS_STANDARD = "com.ninemroom.app.MainActivityStandard"
    private const val ALIAS_MIYU = "com.ninemroom.app.MainActivityMiyu"

    fun current(context: Context): AppIconVariant {
        val pm = context.packageManager
        val miyuComp = ComponentName(context.packageName, ALIAS_MIYU)
        val state = runCatching { pm.getComponentEnabledSetting(miyuComp) }.getOrDefault(
            PackageManager.COMPONENT_ENABLED_STATE_DEFAULT,
        )
        return if (state == PackageManager.COMPONENT_ENABLED_STATE_ENABLED) {
            AppIconVariant.MIYU
        } else {
            AppIconVariant.STANDARD
        }
    }

    fun apply(context: Context, variant: AppIconVariant) {
        val pm = context.packageManager
        val stdComp = ComponentName(context.packageName, ALIAS_STANDARD)
        val miyuComp = ComponentName(context.packageName, ALIAS_MIYU)

        val (enableComp, disableComp) = when (variant) {
            AppIconVariant.MIYU -> miyuComp to stdComp
            AppIconVariant.STANDARD -> stdComp to miyuComp
        }

        runCatching {
            pm.setComponentEnabledSetting(
                enableComp,
                PackageManager.COMPONENT_ENABLED_STATE_ENABLED,
                PackageManager.DONT_KILL_APP,
            )
            pm.setComponentEnabledSetting(
                disableComp,
                PackageManager.COMPONENT_ENABLED_STATE_DISABLED,
                PackageManager.DONT_KILL_APP,
            )
        }
    }
}
