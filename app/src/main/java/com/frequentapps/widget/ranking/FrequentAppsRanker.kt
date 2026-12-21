package com.frequentapps.widget.ranking

import com.frequentapps.widget.model.DailyAppHistory
import com.frequentapps.widget.model.InstalledApp
import com.frequentapps.widget.model.RankedApp
import com.frequentapps.widget.model.WidgetConfig
import kotlin.math.abs
import kotlin.math.exp
import kotlin.math.ln

data class MonthlyUsageFallback(
    val totalTimeForegroundMs: Long,
    val lastTimeUsedMs: Long
)

/**
 * Ranks installed launchable apps using Microsoft Launcher's recency-decayed
 * launch frequency model, blended with monthly foreground engagement during cold start.
 */
object FrequentAppsRanker {

    const val HALF_LIFE_DAYS = 14.0
    private val LAMBDA = ln(2.0) / HALF_LIFE_DAYS
    private const val SCORE_EPSILON = 1e-6

    fun rank(
        installedApps: List<InstalledApp>,
        history: Map<String, DailyAppHistory>,
        monthlyFallback: Map<String, MonthlyUsageFallback>,
        todayEpochDay: Long,
        trackedDays: Int,
        config: WidgetConfig,
        selfPackage: String,
        launcherPackages: Set<String>,
        collapsedCount: Int
    ): List<RankedApp> {
        val clampedTrackedDays = trackedDays.coerceIn(0, 14)
        val coldStartFactor = (14.0 - clampedTrackedDays) / 14.0

        val candidates = installedApps
            .asSequence()
            .filter { app ->
                app.packageName != selfPackage &&
                    app.packageName !in launcherPackages &&
                    app.packageName !in config.hiddenPackages
            }
            .map { app ->
                val appHistory = history[app.packageName]
                var freqScore = 0.0
                var launches7d = 0
                var launches30d = 0

                if (appHistory != null) {
                    for ((day, count) in appHistory.dailyCounts) {
                        val ageDays = todayEpochDay - day
                        if (ageDays in 0..89 && count > 0) {
                            freqScore += count * exp(-LAMBDA * ageDays)
                        }
                        if (ageDays in 0..6) {
                            launches7d += count
                        }
                        if (ageDays in 0..29) {
                            launches30d += count
                        }
                    }
                }

                val fallback = monthlyFallback[app.packageName]
                val monthlyMinutes = ((fallback?.totalTimeForegroundMs ?: 0L).coerceAtLeast(0L)) / 60_000.0
                val coldBonus = if (coldStartFactor > 0.0 && monthlyMinutes > 0.0) {
                    0.25 * ln(1.0 + monthlyMinutes) * coldStartFactor
                } else {
                    0.0
                }

                val totalScore = freqScore + coldBonus
                val lastLaunch = appHistory?.lastLaunchMs ?: 0L
                val monthlyLastUsed = fallback?.lastTimeUsedMs ?: 0L

                Triple(
                    RankedApp(
                        packageName = app.packageName,
                        activityName = app.activityName,
                        label = app.label,
                        score = totalScore,
                        launches7d = launches7d,
                        launches30d = launches30d,
                        lastLaunchMs = if (lastLaunch > 0L) lastLaunch else monthlyLastUsed
                    ),
                    lastLaunch,
                    monthlyLastUsed
                )
            }
            .sortedWith { a, b ->
                val scoreDiff = b.first.score - a.first.score
                if (abs(scoreDiff) > SCORE_EPSILON) {
                    scoreDiff.compareTo(0.0)
                } else if (b.second != a.second) {
                    b.second.compareTo(a.second)
                } else if (b.third != a.third) {
                    b.third.compareTo(a.third)
                } else {
                    a.first.label.compareTo(b.first.label, ignoreCase = true)
                }
            }
            .map { it.first }
            .toList()

        val limit = if (config.showLess) {
            collapsedCount.coerceAtLeast(1)
        } else {
            config.maxApps.coerceAtLeast(1)
        }

        val limited = candidates.take(limit)
        return if (config.reverseOrder) limited.reversed() else limited
    }
}
