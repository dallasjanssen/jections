package app.jections.util

import android.content.ComponentName
import android.content.Context
import android.content.pm.PackageManager
import app.jections.data.AppIcon

/**
 * Switches the launcher icon between the default and the dark "night" variant using activity
 * aliases. Android removes the app from the launcher for a moment while it re-reads the manifest,
 * so exactly one alias must be enabled at any time.
 */
object AppIconSwitcher {
    private const val DEFAULT_ALIAS = "app.jections.DefaultIconAlias"
    private const val NIGHT_ALIAS = "app.jections.NightIconAlias"

    fun apply(context: Context, icon: AppIcon) {
        val pm = context.packageManager
        val pkg = context.packageName
        val enable = if (icon == AppIcon.NIGHT) NIGHT_ALIAS else DEFAULT_ALIAS
        val disable = if (icon == AppIcon.NIGHT) DEFAULT_ALIAS else NIGHT_ALIAS
        runCatching {
            pm.setComponentEnabledSetting(
                ComponentName(pkg, enable),
                PackageManager.COMPONENT_ENABLED_STATE_ENABLED,
                PackageManager.DONT_KILL_APP,
            )
            pm.setComponentEnabledSetting(
                ComponentName(pkg, disable),
                PackageManager.COMPONENT_ENABLED_STATE_DISABLED,
                PackageManager.DONT_KILL_APP,
            )
        }
    }
}
