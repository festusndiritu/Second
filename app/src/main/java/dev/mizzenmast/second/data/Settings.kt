package dev.mizzenmast.second.data

import android.content.Context
import android.content.SharedPreferences
import androidx.core.content.edit

enum class ThemeMode { SYSTEM, LIGHT, DARK }

/** Plain SharedPreferences. No secrets live here — only display choices. */
class Settings(context: Context) {

    private val prefs: SharedPreferences =
        context.applicationContext.getSharedPreferences("second_settings", Context.MODE_PRIVATE)

    var themeMode: ThemeMode
        get() = runCatching { ThemeMode.valueOf(prefs.getString(KEY_THEME, null) ?: "") }
            .getOrDefault(ThemeMode.SYSTEM)
        set(value) = prefs.edit { putString(KEY_THEME, value.name) }

    /** Off by default — Second has its own colours and they're the point. */
    var dynamicColor: Boolean
        get() = prefs.getBoolean(KEY_DYNAMIC, false)
        set(value) = prefs.edit { putBoolean(KEY_DYNAMIC, value) }

    var appLockEnabled: Boolean
        get() = prefs.getBoolean(KEY_LOCK, false)
        set(value) = prefs.edit { putBoolean(KEY_LOCK, value) }

    /** FLAG_SECURE: blocks screenshots and hides the app from the recents preview. */
    var blockScreenshots: Boolean
        get() = prefs.getBoolean(KEY_SECURE, true)
        set(value) = prefs.edit { putBoolean(KEY_SECURE, value) }

    /** Epoch millis of the last successful Drive backup, or 0. */
    var lastDriveBackup: Long
        get() = prefs.getLong(KEY_LAST_BACKUP, 0L)
        set(value) = prefs.edit { putLong(KEY_LAST_BACKUP, value) }

    private companion object {
        const val KEY_THEME = "theme_mode"
        const val KEY_DYNAMIC = "dynamic_color"
        const val KEY_LOCK = "app_lock_enabled"
        const val KEY_SECURE = "block_screenshots"
        const val KEY_LAST_BACKUP = "last_drive_backup"
    }
}
