package com.frequentapps.widget.model

enum class ThemeMode(val id: String) {
    SYSTEM("system"),
    DARK("dark"),
    LIGHT("light");

    companion object {
        fun fromId(id: String?): ThemeMode =
            entries.firstOrNull { it.id == id } ?: DARK
    }
}

data class WidgetConfig(
    val themeMode: ThemeMode = ThemeMode.DARK,
    val opacityPercent: Int = 96,
    val columnsMode: Int = 0, // 0 = Auto, 4..7 = fixed
    val showHeader: Boolean = true,
    val showLabels: Boolean = true,
    val reverseOrder: Boolean = false,
    val showLess: Boolean = false,
    val maxApps: Int = 50,
    val scrollable: Boolean = true,
    val launcherLaunchesOnly: Boolean = true,
    val hiddenPackages: Set<String> = emptySet()
)

data class InstalledApp(
    val packageName: String,
    val activityName: String,
    val label: String
)

data class RankedApp(
    val packageName: String,
    val activityName: String,
    val label: String,
    val score: Double,
    val launches7d: Int,
    val launches30d: Int,
    val lastLaunchMs: Long
)

data class DailyAppHistory(
    val dailyCounts: Map<Long, Int> = emptyMap(),
    val lastLaunchMs: Long = 0L
)
