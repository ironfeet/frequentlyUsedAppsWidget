package com.frequentapps.widget

import com.frequentapps.widget.model.DailyAppHistory
import com.frequentapps.widget.model.InstalledApp
import com.frequentapps.widget.model.WidgetConfig
import com.frequentapps.widget.ranking.FrequentAppsRanker
import com.frequentapps.widget.ranking.MonthlyUsageFallback
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Test

class FrequentAppsRankerTest {

    private val apps = listOf(
        InstalledApp("com.whatsapp", "Main", "WhatsApp"),
        InstalledApp("com.tencent.mm", "Main", "WeChat"),
        InstalledApp("com.grabtaxi.passenger", "Main", "Grab"),
        InstalledApp("com.frequentapps.widget", "Main", "Frequently Used Apps"),
        InstalledApp("com.google.android.apps.nexuslauncher", "Main", "Pixel Launcher")
    )

    @Test
    fun recencyDecayPrefersRecentConsistentUsageOverStaleBurst() {
        val today = 20_000L
        val history = mapOf(
            // 10 launches 28 days ago -> decayed by 0.25 -> ~2.5
            "com.tencent.mm" to DailyAppHistory(
                dailyCounts = mapOf(today - 28L to 10),
                lastLaunchMs = (today - 28L) * 86_400_000L
            ),
            // 5 launches today -> 5.0
            "com.whatsapp" to DailyAppHistory(
                dailyCounts = mapOf(today to 5),
                lastLaunchMs = today * 86_400_000L
            )
        )

        val ranked = FrequentAppsRanker.rank(
            installedApps = apps,
            history = history,
            monthlyFallback = emptyMap(),
            todayEpochDay = today,
            trackedDays = 14,
            config = WidgetConfig(),
            selfPackage = "com.frequentapps.widget",
            launcherPackages = setOf("com.google.android.apps.nexuslauncher"),
            collapsedCount = 10
        )

        assertEquals(listOf("com.whatsapp", "com.tencent.mm", "com.grabtaxi.passenger"), ranked.map { it.packageName })
        assertEquals(5, ranked[0].launches7d)
        assertEquals(10, ranked[1].launches30d)
    }

    @Test
    fun respectsHiddenAppsSelfLauncherReverseAndShowLess() {
        val today = 20_000L
        val history = mapOf(
            "com.whatsapp" to DailyAppHistory(mapOf(today to 8), 300L),
            "com.tencent.mm" to DailyAppHistory(mapOf(today to 5), 200L),
            "com.grabtaxi.passenger" to DailyAppHistory(mapOf(today to 2), 100L)
        )

        val config = WidgetConfig(
            hiddenPackages = setOf("com.tencent.mm"),
            reverseOrder = true,
            showLess = true
        )

        val ranked = FrequentAppsRanker.rank(
            installedApps = apps,
            history = history,
            monthlyFallback = emptyMap(),
            todayEpochDay = today,
            trackedDays = 14,
            config = config,
            selfPackage = "com.frequentapps.widget",
            launcherPackages = setOf("com.google.android.apps.nexuslauncher"),
            collapsedCount = 2
        )

        assertEquals(2, ranked.size)
        assertFalse(ranked.any { it.packageName == "com.tencent.mm" })
        assertFalse(ranked.any { it.packageName == "com.frequentapps.widget" })
        assertEquals(listOf("com.grabtaxi.passenger", "com.whatsapp"), ranked.map { it.packageName })
    }

    @Test
    fun coldStartFallbackUsesMonthlyForegroundTime() {
        val today = 20_000L
        val fallback = mapOf(
            "com.grabtaxi.passenger" to MonthlyUsageFallback(totalTimeForegroundMs = 45 * 60_000L, lastTimeUsedMs = 500L),
            "com.whatsapp" to MonthlyUsageFallback(totalTimeForegroundMs = 5 * 60_000L, lastTimeUsedMs = 400L)
        )

        val ranked = FrequentAppsRanker.rank(
            installedApps = apps,
            history = emptyMap(),
            monthlyFallback = fallback,
            todayEpochDay = today,
            trackedDays = 1,
            config = WidgetConfig(),
            selfPackage = "com.frequentapps.widget",
            launcherPackages = setOf("com.google.android.apps.nexuslauncher"),
            collapsedCount = 10
        )

        assertEquals("com.grabtaxi.passenger", ranked.first().packageName)
    }

    @Test
    fun staticWidgetLimitBeforeReverseKeepsTopApps() {
        val today = 20_000L
        val history = mapOf(
            "com.whatsapp" to DailyAppHistory(mapOf(today to 10), 300L),
            "com.tencent.mm" to DailyAppHistory(mapOf(today to 6), 200L),
            "com.grabtaxi.passenger" to DailyAppHistory(mapOf(today to 2), 100L)
        )
        val config = WidgetConfig(reverseOrder = true, showLess = false, maxApps = 2)
        val ranked = FrequentAppsRanker.rank(
            installedApps = apps,
            history = history,
            monthlyFallback = emptyMap(),
            todayEpochDay = today,
            trackedDays = 14,
            config = config,
            selfPackage = "com.frequentapps.widget",
            launcherPackages = setOf("com.google.android.apps.nexuslauncher"),
            collapsedCount = 2
        )
        assertEquals(listOf("com.tencent.mm", "com.whatsapp"), ranked.map { it.packageName })
    }
}
