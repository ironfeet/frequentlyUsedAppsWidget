package com.frequentapps.widget.ranking

import com.frequentapps.widget.model.DailyAppHistory
import kotlin.math.abs

data class RawUsageEvent(
    val packageName: String,
    val eventType: Int,
    val timestampMs: Long
)

data class AggregationResult(
    val updatedHistory: Map<String, DailyAppHistory>,
    val newLastSyncedTs: Long,
    val newLastForegroundPkg: String?,
    val newPendingLauncherLaunch: Boolean,
    val newLaunchesRecorded: Int,
    val newDirectLaunchDedupPkg: String? = null,
    val newDirectLaunchDedupTs: Long = 0L
)

/**
 * Pure Kotlin aggregator that converts Android UsageEvents into deduplicated per-day
 * launch counts. In [launcherLaunchesOnly] mode (matching Microsoft Launcher), only
 * launches initiated from a home launcher or this widget are counted—excluding
 * app-to-app redirects, automation jumps, and password-manager autofill overlays.
 */
object UsageEventAggregator {

    const val EVENT_ACTIVITY_RESUMED = 1
    const val EVENT_SCREEN_NON_INTERACTIVE = 16
    const val EVENT_KEYGUARD_SHOWN = 17
    const val SESSION_GAP_RESET_MS = 30L * 60L * 1000L
    const val DIRECT_LAUNCH_DEDUP_WINDOW_MS = 5_000L

    fun aggregateNewLaunches(
        events: List<RawUsageEvent>,
        launchablePackages: Set<String>,
        existingHistory: Map<String, DailyAppHistory>,
        lastSyncedTs: Long,
        lastForegroundPkg: String?,
        launcherPackages: Set<String> = emptySet(),
        selfPackage: String = "",
        launcherLaunchesOnly: Boolean = true,
        pendingLauncherLaunch: Boolean = false,
        directLaunchDedupPkg: String? = null,
        directLaunchDedupTs: Long = 0L,
        dayBucketFn: (Long) -> Long = { ts -> ts / 86_400_000L }
    ): AggregationResult {
        val mutableHistory = existingHistory.mapValues { (_, hist) ->
            Pair(hist.dailyCounts.toMutableMap(), hist.lastLaunchMs)
        }.toMutableMap()

        var maxTs = lastSyncedTs
        var fgPkg = lastForegroundPkg
        var pendingLauncher = pendingLauncherLaunch
        var lastEventTs = lastSyncedTs
        var recordedCount = 0
        var dedupPkg = directLaunchDedupPkg
        var dedupTs = directLaunchDedupTs

        val sorted = events
            .asSequence()
            .filter { it.timestampMs > lastSyncedTs }
            .sortedBy { it.timestampMs }

        for (event in sorted) {
            if (event.timestampMs > maxTs) {
                maxTs = event.timestampMs
            }

            if (lastEventTs > 0L && event.timestampMs - lastEventTs > SESSION_GAP_RESET_MS) {
                fgPkg = null
                pendingLauncher = false
            }

            when (event.eventType) {
                EVENT_SCREEN_NON_INTERACTIVE, EVENT_KEYGUARD_SHOWN -> {
                    fgPkg = null
                    pendingLauncher = false
                    lastEventTs = event.timestampMs
                }
                EVENT_ACTIVITY_RESUMED -> {
                    val pkg = event.packageName
                    if (pkg in launcherPackages || (selfPackage.isNotEmpty() && pkg == selfPackage)) {
                        pendingLauncher = true
                        fgPkg = null
                        lastEventTs = event.timestampMs
                    } else if (pkg in launchablePackages) {
                        val isDirectLaunchEcho = dedupPkg != null &&
                            pkg == dedupPkg &&
                            dedupTs > 0L &&
                            abs(event.timestampMs - dedupTs) <= DIRECT_LAUNCH_DEDUP_WINDOW_MS
                        if (isDirectLaunchEcho) {
                            val existing = mutableHistory[pkg]
                            if (existing != null && event.timestampMs > existing.second) {
                                mutableHistory[pkg] = Pair(existing.first, event.timestampMs)
                            }
                            dedupPkg = null
                            dedupTs = 0L
                        } else {
                            val shouldCount = if (launcherLaunchesOnly) {
                                pendingLauncher
                            } else {
                                pkg != fgPkg
                            }
                            if (shouldCount) {
                                val day = dayBucketFn(event.timestampMs)
                                val entry = mutableHistory.getOrPut(pkg) {
                                    Pair(mutableMapOf(), 0L)
                                }
                                entry.first[day] = (entry.first[day] ?: 0) + 1
                                if (event.timestampMs > entry.second) {
                                    mutableHistory[pkg] = Pair(entry.first, event.timestampMs)
                                }
                                recordedCount++
                            }
                        }
                        pendingLauncher = false
                        fgPkg = pkg
                        lastEventTs = event.timestampMs
                    }
                    // Transient non-launchable packages (android, systemui, IMEs, permission dialogs)
                    // leave pendingLauncher and fgPkg unchanged.
                }
            }
        }

        val finalHistory = mutableHistory.mapValues { (_, pair) ->
            DailyAppHistory(
                dailyCounts = pair.first.toMap(),
                lastLaunchMs = pair.second
            )
        }

        return AggregationResult(
            updatedHistory = finalHistory,
            newLastSyncedTs = maxTs,
            newLastForegroundPkg = fgPkg,
            newPendingLauncherLaunch = pendingLauncher,
            newLaunchesRecorded = recordedCount,
            newDirectLaunchDedupPkg = dedupPkg,
            newDirectLaunchDedupTs = dedupTs
        )
    }

    fun pruneOldDays(
        history: Map<String, DailyAppHistory>,
        todayEpochDay: Long,
        keepDays: Int = 90
    ): Map<String, DailyAppHistory> {
        val minKeepDay = todayEpochDay - (keepDays - 1)
        val out = LinkedHashMap<String, DailyAppHistory>(history.size)
        for ((pkg, entry) in history) {
            val kept = entry.dailyCounts.filterKeys { it >= minKeepDay }
            if (kept.isNotEmpty()) {
                out[pkg] = entry.copy(dailyCounts = kept)
            }
        }
        return out
    }
}
