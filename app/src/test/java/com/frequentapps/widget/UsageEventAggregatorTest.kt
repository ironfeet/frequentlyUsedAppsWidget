package com.frequentapps.widget

import com.frequentapps.widget.model.DailyAppHistory
import com.frequentapps.widget.ranking.RawUsageEvent
import com.frequentapps.widget.ranking.UsageEventAggregator
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class UsageEventAggregatorTest {

    private val launchable = setOf(
        "com.whatsapp",
        "com.tencent.mm",
        "com.grabtaxi.passenger",
        "io.mvlchain.tada",
        "com.android.chrome",
        "com.x8bit.bitwarden"
    )
    private val launchers = setOf("com.microsoft.launcher", "com.google.android.apps.nexuslauncher")

    @Test
    fun launcherOnlyModeIgnoresAppToAppAndAutofillSwitches() {
        val day0 = 20_000L
        val baseTs = day0 * 86_400_000L + 3_600_000L
        val events = listOf(
            // Launcher -> Grab (counted)
            RawUsageEvent("com.microsoft.launcher", UsageEventAggregator.EVENT_ACTIVITY_RESUMED, baseTs + 1_000L),
            RawUsageEvent("com.grabtaxi.passenger", UsageEventAggregator.EVENT_ACTIVITY_RESUMED, baseTs + 2_000L),
            // App-to-app automation jump Grab -> TADA (NOT counted)
            RawUsageEvent("io.mvlchain.tada", UsageEventAggregator.EVENT_ACTIVITY_RESUMED, baseTs + 6_000L),
            // Launcher -> Chrome (counted)
            RawUsageEvent("com.microsoft.launcher", UsageEventAggregator.EVENT_ACTIVITY_RESUMED, baseTs + 10_000L),
            RawUsageEvent("com.android.chrome", UsageEventAggregator.EVENT_ACTIVITY_RESUMED, baseTs + 11_000L),
            // Autofill switch Chrome -> Bitwarden (NOT counted)
            RawUsageEvent("com.x8bit.bitwarden", UsageEventAggregator.EVENT_ACTIVITY_RESUMED, baseTs + 13_000L),
            // Launcher -> transient android dialog -> WhatsApp (counted)
            RawUsageEvent("com.microsoft.launcher", UsageEventAggregator.EVENT_ACTIVITY_RESUMED, baseTs + 20_000L),
            RawUsageEvent("android", UsageEventAggregator.EVENT_ACTIVITY_RESUMED, baseTs + 20_500L),
            RawUsageEvent("com.whatsapp", UsageEventAggregator.EVENT_ACTIVITY_RESUMED, baseTs + 21_000L)
        )

        val res = UsageEventAggregator.aggregateNewLaunches(
            events = events,
            launchablePackages = launchable,
            existingHistory = emptyMap(),
            lastSyncedTs = 0L,
            lastForegroundPkg = null,
            launcherPackages = launchers,
            selfPackage = "com.frequentapps.widget",
            launcherLaunchesOnly = true
        )

        assertEquals(3, res.newLaunchesRecorded)
        assertEquals(1, res.updatedHistory["com.grabtaxi.passenger"]?.dailyCounts?.get(day0))
        assertEquals(1, res.updatedHistory["com.android.chrome"]?.dailyCounts?.get(day0))
        assertEquals(1, res.updatedHistory["com.whatsapp"]?.dailyCounts?.get(day0))
        assertNull(res.updatedHistory["io.mvlchain.tada"])
        assertNull(res.updatedHistory["com.x8bit.bitwarden"])
    }

    @Test
    fun allTransitionsModeDoesNotDoubleCountTransientSystemDialogs() {
        val day0 = 20_000L
        val baseTs = day0 * 86_400_000L + 3_600_000L
        val events = listOf(
            RawUsageEvent("com.whatsapp", UsageEventAggregator.EVENT_ACTIVITY_RESUMED, baseTs + 1_000L),
            RawUsageEvent("android", UsageEventAggregator.EVENT_ACTIVITY_RESUMED, baseTs + 5_000L),
            RawUsageEvent("com.whatsapp", UsageEventAggregator.EVENT_ACTIVITY_RESUMED, baseTs + 8_000L),
            RawUsageEvent("com.google.android.apps.nexuslauncher", UsageEventAggregator.EVENT_ACTIVITY_RESUMED, baseTs + 10_000L),
            RawUsageEvent("com.whatsapp", UsageEventAggregator.EVENT_ACTIVITY_RESUMED, baseTs + 12_000L),
            RawUsageEvent("android", UsageEventAggregator.EVENT_SCREEN_NON_INTERACTIVE, baseTs + 20_000L),
            RawUsageEvent("com.whatsapp", UsageEventAggregator.EVENT_ACTIVITY_RESUMED, baseTs + 25_000L)
        )

        val res = UsageEventAggregator.aggregateNewLaunches(
            events = events,
            launchablePackages = launchable,
            existingHistory = emptyMap(),
            lastSyncedTs = 0L,
            lastForegroundPkg = null,
            launcherPackages = launchers,
            launcherLaunchesOnly = false
        )

        assertEquals(3, res.newLaunchesRecorded)
        assertEquals(3, res.updatedHistory["com.whatsapp"]?.dailyCounts?.get(day0))
    }

    @Test
    fun ignoresEventsAlreadySyncedAndPrunesOldDays() {
        val today = 20_100L
        val existing = mapOf(
            "com.whatsapp" to DailyAppHistory(
                dailyCounts = mapOf(today - 100L to 5, today - 10L to 2),
                lastLaunchMs = 5_000L
            )
        )
        val events = listOf(
            RawUsageEvent("com.microsoft.launcher", UsageEventAggregator.EVENT_ACTIVITY_RESUMED, 3_500L),
            RawUsageEvent("com.tencent.mm", UsageEventAggregator.EVENT_ACTIVITY_RESUMED, 4_000L),
            RawUsageEvent("com.microsoft.launcher", UsageEventAggregator.EVENT_ACTIVITY_RESUMED, 5_500L),
            RawUsageEvent("com.tencent.mm", UsageEventAggregator.EVENT_ACTIVITY_RESUMED, 6_000L)
        )

        val res = UsageEventAggregator.aggregateNewLaunches(
            events = events,
            launchablePackages = launchable,
            existingHistory = existing,
            lastSyncedTs = 5_000L,
            lastForegroundPkg = null,
            launcherPackages = launchers,
            launcherLaunchesOnly = true
        )
        assertEquals(1, res.newLaunchesRecorded)
        assertEquals(6_000L, res.newLastSyncedTs)

        val pruned = UsageEventAggregator.pruneOldDays(res.updatedHistory, todayEpochDay = today, keepDays = 90)
        assertFalse(pruned["com.whatsapp"]!!.dailyCounts.containsKey(today - 100L))
        assertTrue(pruned["com.whatsapp"]!!.dailyCounts.containsKey(today - 10L))
        assertNull(pruned["nonexistent"])
    }

    @Test
    fun deduplicatesDirectLaunchEchoWithoutDroppingSubsequentLaunch() {
        val day0 = 20_000L
        val baseTs = day0 * 86_400_000L + 3_600_000L
        val directTs = baseTs + 1_000L
        val prePopulated = mapOf(
            "com.whatsapp" to DailyAppHistory(dailyCounts = mapOf(day0 to 1), lastLaunchMs = directTs)
        )

        // First echo arrived 300ms after recordDirectLaunch (following AppDrawerActivity resume)
        val echoEvents = listOf(
            RawUsageEvent("com.frequentapps.widget", UsageEventAggregator.EVENT_ACTIVITY_RESUMED, directTs - 200L),
            RawUsageEvent("com.whatsapp", UsageEventAggregator.EVENT_ACTIVITY_RESUMED, directTs + 300L)
        )
        val echoRes = UsageEventAggregator.aggregateNewLaunches(
            events = echoEvents,
            launchablePackages = launchable,
            existingHistory = prePopulated,
            lastSyncedTs = 0L,
            lastForegroundPkg = null,
            launcherPackages = launchers,
            selfPackage = "com.frequentapps.widget",
            launcherLaunchesOnly = true,
            pendingLauncherLaunch = false,
            directLaunchDedupPkg = "com.whatsapp",
            directLaunchDedupTs = directTs
        )
        assertEquals(0, echoRes.newLaunchesRecorded)
        assertEquals(1, echoRes.updatedHistory["com.whatsapp"]?.dailyCounts?.get(day0))
        assertNull(echoRes.newDirectLaunchDedupPkg)

        // Subsequent launch from launcher of the same app must still count normally
        val nextEvents = listOf(
            RawUsageEvent("com.google.android.apps.nexuslauncher", UsageEventAggregator.EVENT_ACTIVITY_RESUMED, directTs + 4_000L),
            RawUsageEvent("com.whatsapp", UsageEventAggregator.EVENT_ACTIVITY_RESUMED, directTs + 4_500L)
        )
        val nextRes = UsageEventAggregator.aggregateNewLaunches(
            events = nextEvents,
            launchablePackages = launchable,
            existingHistory = echoRes.updatedHistory,
            lastSyncedTs = echoRes.newLastSyncedTs,
            lastForegroundPkg = echoRes.newLastForegroundPkg,
            launcherPackages = launchers,
            selfPackage = "com.frequentapps.widget",
            launcherLaunchesOnly = true,
            pendingLauncherLaunch = echoRes.newPendingLauncherLaunch,
            directLaunchDedupPkg = echoRes.newDirectLaunchDedupPkg,
            directLaunchDedupTs = echoRes.newDirectLaunchDedupTs
        )
        assertEquals(1, nextRes.newLaunchesRecorded)
        assertEquals(2, nextRes.updatedHistory["com.whatsapp"]?.dailyCounts?.get(day0))
    }

    @Test
    fun pruneOldDaysRemovesCompletelyExpiredPackages() {
        val today = 20_100L
        val history = mapOf(
            "com.old.app" to DailyAppHistory(dailyCounts = mapOf(today - 120L to 4), lastLaunchMs = 999L),
            "com.active.app" to DailyAppHistory(dailyCounts = mapOf(today - 5L to 2), lastLaunchMs = 1_500L)
        )
        val pruned = UsageEventAggregator.pruneOldDays(history, todayEpochDay = today, keepDays = 90)
        assertNull(pruned["com.old.app"])
        assertEquals(2, pruned["com.active.app"]?.dailyCounts?.get(today - 5L))
    }
}
