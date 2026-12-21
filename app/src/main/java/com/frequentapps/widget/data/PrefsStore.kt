package com.frequentapps.widget.data

import android.content.Context
import com.frequentapps.widget.model.ThemeMode
import com.frequentapps.widget.model.WidgetConfig

class PrefsStore(context: Context) {

    private val prefs = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)

    fun loadConfig(): WidgetConfig = WidgetConfig(
        themeMode = ThemeMode.fromId(prefs.getString(KEY_THEME_MODE, ThemeMode.DARK.id)),
        opacityPercent = prefs.getInt(KEY_OPACITY_PERCENT, 96).coerceIn(0, 100),
        columnsMode = prefs.getInt(KEY_COLUMNS_MODE, 0),
        showHeader = prefs.getBoolean(KEY_SHOW_HEADER, true),
        showLabels = prefs.getBoolean(KEY_SHOW_LABELS, true),
        reverseOrder = prefs.getBoolean(KEY_REVERSE_ORDER, false),
        showLess = prefs.getBoolean(KEY_SHOW_LESS, false),
        maxApps = prefs.getInt(KEY_MAX_APPS, 50),
        scrollable = prefs.getBoolean(KEY_SCROLLABLE, true),
        launcherLaunchesOnly = prefs.getBoolean(KEY_LAUNCHER_ONLY, true),
        hiddenPackages = prefs.getStringSet(KEY_HIDDEN_PACKAGES, emptySet())?.toSet() ?: emptySet()
    )

    fun saveConfig(config: WidgetConfig) {
        prefs.edit()
            .putString(KEY_THEME_MODE, config.themeMode.id)
            .putInt(KEY_OPACITY_PERCENT, config.opacityPercent.coerceIn(0, 100))
            .putInt(KEY_COLUMNS_MODE, config.columnsMode)
            .putBoolean(KEY_SHOW_HEADER, config.showHeader)
            .putBoolean(KEY_SHOW_LABELS, config.showLabels)
            .putBoolean(KEY_REVERSE_ORDER, config.reverseOrder)
            .putBoolean(KEY_SHOW_LESS, config.showLess)
            .putInt(KEY_MAX_APPS, config.maxApps)
            .putBoolean(KEY_SCROLLABLE, config.scrollable)
            .putBoolean(KEY_LAUNCHER_ONLY, config.launcherLaunchesOnly)
            .putStringSet(KEY_HIDDEN_PACKAGES, config.hiddenPackages)
            .apply()
    }

    fun updateConfig(transform: (WidgetConfig) -> WidgetConfig): WidgetConfig {
        val updated = transform(loadConfig())
        saveConfig(updated)
        return updated
    }

    var lastSyncedEventTs: Long
        get() = prefs.getLong(KEY_LAST_SYNCED_TS, 0L)
        set(value) = prefs.edit().putLong(KEY_LAST_SYNCED_TS, value).apply()

    var lastForegroundPkg: String?
        get() = prefs.getString(KEY_LAST_FG_PKG, null)
        set(value) = prefs.edit().putString(KEY_LAST_FG_PKG, value).apply()

    var firstTrackedDay: Long
        get() = prefs.getLong(KEY_FIRST_TRACKED_DAY, -1L)
        set(value) = prefs.edit().putLong(KEY_FIRST_TRACKED_DAY, value).apply()

    var pendingLauncherLaunch: Boolean
        get() = prefs.getBoolean(KEY_PENDING_LAUNCHER, false)
        set(value) = prefs.edit().putBoolean(KEY_PENDING_LAUNCHER, value).apply()

    var historySchemaVersion: Int
        get() = prefs.getInt(KEY_HISTORY_SCHEMA_VERSION, 1)
        set(value) = prefs.edit().putInt(KEY_HISTORY_SCHEMA_VERSION, value).apply()

    var lastDirectLaunchPkg: String?
        get() = prefs.getString(KEY_LAST_DIRECT_LAUNCH_PKG, null)
        set(value) = prefs.edit().putString(KEY_LAST_DIRECT_LAUNCH_PKG, value).apply()

    var lastDirectLaunchTs: Long
        get() = prefs.getLong(KEY_LAST_DIRECT_LAUNCH_TS, 0L)
        set(value) = prefs.edit().putLong(KEY_LAST_DIRECT_LAUNCH_TS, value).apply()

    fun resetSyncState() {
        prefs.edit()
            .putLong(KEY_LAST_SYNCED_TS, 0L)
            .remove(KEY_LAST_FG_PKG)
            .putBoolean(KEY_PENDING_LAUNCHER, false)
            .putLong(KEY_FIRST_TRACKED_DAY, -1L)
            .remove(KEY_LAST_DIRECT_LAUNCH_PKG)
            .putLong(KEY_LAST_DIRECT_LAUNCH_TS, 0L)
            .putInt(KEY_HISTORY_SCHEMA_VERSION, CURRENT_HISTORY_VERSION)
            .apply()
    }

    fun getWidgetWidthDp(appWidgetId: Int): Int =
        prefs.getInt(KEY_WIDGET_WIDTH_PREFIX + appWidgetId, 0)

    fun setWidgetWidthDp(appWidgetId: Int, widthDp: Int) {
        prefs.edit().putInt(KEY_WIDGET_WIDTH_PREFIX + appWidgetId, widthDp).apply()
    }

    fun removeWidgetWidthDp(appWidgetId: Int) {
        prefs.edit().remove(KEY_WIDGET_WIDTH_PREFIX + appWidgetId).apply()
    }

    fun getWidgetHeightDp(appWidgetId: Int): Int =
        prefs.getInt(KEY_WIDGET_HEIGHT_PREFIX + appWidgetId, 0)

    fun setWidgetHeightDp(appWidgetId: Int, heightDp: Int) {
        prefs.edit().putInt(KEY_WIDGET_HEIGHT_PREFIX + appWidgetId, heightDp).apply()
    }

    fun removeWidgetHeightDp(appWidgetId: Int) {
        prefs.edit().remove(KEY_WIDGET_HEIGHT_PREFIX + appWidgetId).apply()
    }

    companion object {
        private const val PREFS_NAME = "frequent_apps_widget_prefs"
        private const val KEY_THEME_MODE = "theme_mode"
        private const val KEY_OPACITY_PERCENT = "opacity_percent"
        private const val KEY_COLUMNS_MODE = "columns_mode"
        private const val KEY_SHOW_HEADER = "show_header"
        private const val KEY_SHOW_LABELS = "show_labels"
        private const val KEY_REVERSE_ORDER = "reverse_order"
        private const val KEY_SHOW_LESS = "show_less"
        private const val KEY_MAX_APPS = "max_apps"
        private const val KEY_SCROLLABLE = "scrollable"
        private const val KEY_LAUNCHER_ONLY = "launcher_launches_only"
        private const val KEY_HIDDEN_PACKAGES = "hidden_packages"
        private const val KEY_LAST_SYNCED_TS = "last_synced_event_ts"
        private const val KEY_LAST_FG_PKG = "last_foreground_pkg"
        private const val KEY_FIRST_TRACKED_DAY = "first_tracked_day"
        private const val KEY_PENDING_LAUNCHER = "pending_launcher_launch"
        private const val KEY_HISTORY_SCHEMA_VERSION = "history_schema_version"
        private const val KEY_LAST_DIRECT_LAUNCH_PKG = "last_direct_launch_pkg"
        private const val KEY_LAST_DIRECT_LAUNCH_TS = "last_direct_launch_ts"
        private const val KEY_WIDGET_WIDTH_PREFIX = "widget_width_"
        private const val KEY_WIDGET_HEIGHT_PREFIX = "widget_height_"
        const val CURRENT_HISTORY_VERSION = 2
    }
}
