package com.frequentapps.widget.data

import android.app.AppOpsManager
import android.app.usage.UsageEvents
import android.app.usage.UsageStatsManager
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import android.os.Process
import com.frequentapps.widget.drawer.DrawerStore
import com.frequentapps.widget.model.DailyAppHistory
import com.frequentapps.widget.model.InstalledApp
import com.frequentapps.widget.model.RankedApp
import com.frequentapps.widget.model.WidgetConfig
import com.frequentapps.widget.ranking.FrequentAppsRanker
import com.frequentapps.widget.ranking.MonthlyUsageFallback
import com.frequentapps.widget.ranking.RawUsageEvent
import com.frequentapps.widget.ranking.UsageEventAggregator
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import kotlin.math.max

class UsageRepository(private val context: Context) {

    private val prefs = PrefsStore(context)
    private val historyStore = LaunchHistoryStore(context)

    fun hasUsageAccess(): Boolean {
        val appOps = context.getSystemService(Context.APP_OPS_SERVICE) as? AppOpsManager
            ?: return false
        val mode = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            appOps.unsafeCheckOpNoThrow(
                AppOpsManager.OPSTR_GET_USAGE_STATS,
                Process.myUid(),
                context.packageName
            )
        } else {
            @Suppress("DEPRECATION")
            appOps.checkOpNoThrow(
                AppOpsManager.OPSTR_GET_USAGE_STATS,
                Process.myUid(),
                context.packageName
            )
        }
        if (mode == AppOpsManager.MODE_ALLOWED) return true
        if (mode != AppOpsManager.MODE_DEFAULT) return false

        // Some OEM/OS builds report MODE_DEFAULT until queried; verify via UsageStatsManager.
        val usm = context.getSystemService(Context.USAGE_STATS_SERVICE) as? UsageStatsManager
            ?: return false
        val now = System.currentTimeMillis()
        val stats = usm.queryUsageStats(UsageStatsManager.INTERVAL_DAILY, now - 86_400_000L, now)
        return !stats.isNullOrEmpty()
    }

    fun queryInstalledLaunchableApps(): List<InstalledApp> {
        val pm = context.packageManager
        val intent = Intent(Intent.ACTION_MAIN).apply {
            addCategory(Intent.CATEGORY_LAUNCHER)
        }
        val resolveInfos = pm.queryIntentActivities(intent, PackageManager.MATCH_ALL)
        val seen = HashSet<String>(resolveInfos.size)
        val apps = ArrayList<InstalledApp>(resolveInfos.size)
        for (ri in resolveInfos) {
            val ai = ri.activityInfo ?: continue
            val pkg = ai.packageName ?: continue
            if (!seen.add(pkg)) continue
            val label = ri.loadLabel(pm)?.toString()?.trim().orEmpty().ifEmpty { pkg }
            apps += InstalledApp(
                packageName = pkg,
                activityName = ai.name.orEmpty(),
                label = label
            )
        }
        return apps.sortedBy { it.label.lowercase() }
    }

    fun queryLauncherPackages(): Set<String> {
        val pm = context.packageManager
        val homeIntent = Intent(Intent.ACTION_MAIN).apply {
            addCategory(Intent.CATEGORY_HOME)
        }
        return pm.queryIntentActivities(homeIntent, PackageManager.MATCH_ALL)
            .mapNotNull { it.activityInfo?.packageName }
            .toSet()
    }

    fun resetAndResync(
        config: WidgetConfig = prefs.loadConfig(),
        collapsedCount: Int = 10
    ): List<RankedApp> = synchronized(SYNC_LOCK) {
        historyStore.clear()
        prefs.resetSyncState()
        return syncAndRank(config = config, collapsedCount = collapsedCount, syncEvents = true)
    }

    fun syncAndRankForDrawer(syncEvents: Boolean = true): List<RankedApp> = synchronized(SYNC_LOCK) {
        val widgetConfig = prefs.loadConfig()
        val drawerConfig = WidgetConfig(
            launcherLaunchesOnly = widgetConfig.launcherLaunchesOnly,
            showLess = false,
            reverseOrder = false,
            maxApps = Int.MAX_VALUE,
            hiddenPackages = emptySet()
        )
        return syncAndRank(
            config = drawerConfig,
            collapsedCount = Int.MAX_VALUE,
            syncEvents = syncEvents,
            includeDrawerHidden = false
        )
    }

    fun syncAndRank(
        config: WidgetConfig = prefs.loadConfig(),
        collapsedCount: Int = 10,
        syncEvents: Boolean = true,
        includeDrawerHidden: Boolean = true
    ): List<RankedApp> = synchronized(SYNC_LOCK) {
        if (prefs.historySchemaVersion < PrefsStore.CURRENT_HISTORY_VERSION) {
            historyStore.clear()
            prefs.resetSyncState()
        }

        val installed = queryInstalledLaunchableApps()
        val launcherPackages = queryLauncherPackages()
        val launchableSet = installed
            .map { it.packageName }
            .filter { it !in launcherPackages && it != context.packageName }
            .toSet()
        val zone = ZoneId.systemDefault()
        val today = LocalDate.now(zone).toEpochDay()

        val initialHistory = historyStore.load()
        var history = initialHistory
        val monthlyFallback = HashMap<String, MonthlyUsageFallback>()

        if (hasUsageAccess()) {
            val usm = context.getSystemService(Context.USAGE_STATS_SERVICE) as? UsageStatsManager
            val now = System.currentTimeMillis()
            if (usm != null) {
                if (syncEvents) {
                    val lastSynced = prefs.lastSyncedEventTs
                    val lookbackStart = now - FOURTEEN_DAYS_MS
                    val startMs = if (lastSynced > 0L) max(lastSynced - 1000L, lookbackStart) else lookbackStart

                    val rawEvents = ArrayList<RawUsageEvent>()
                    val usageEvents = usm.queryEvents(startMs, now)
                    val ev = UsageEvents.Event()
                    while (usageEvents.hasNextEvent()) {
                        usageEvents.getNextEvent(ev)
                        val t = ev.eventType
                        if (t == UsageEventAggregator.EVENT_ACTIVITY_RESUMED ||
                            t == UsageEventAggregator.EVENT_SCREEN_NON_INTERACTIVE ||
                            t == UsageEventAggregator.EVENT_KEYGUARD_SHOWN
                        ) {
                            val pkg = ev.packageName ?: continue
                            rawEvents += RawUsageEvent(
                                packageName = pkg,
                                eventType = t,
                                timestampMs = ev.timeStamp
                            )
                        }
                    }

                    val agg = UsageEventAggregator.aggregateNewLaunches(
                        events = rawEvents,
                        launchablePackages = launchableSet,
                        existingHistory = history,
                        lastSyncedTs = lastSynced,
                        lastForegroundPkg = prefs.lastForegroundPkg,
                        launcherPackages = launcherPackages,
                        selfPackage = context.packageName,
                        launcherLaunchesOnly = config.launcherLaunchesOnly,
                        pendingLauncherLaunch = prefs.pendingLauncherLaunch,
                        directLaunchDedupPkg = prefs.lastDirectLaunchPkg,
                        directLaunchDedupTs = prefs.lastDirectLaunchTs,
                        dayBucketFn = { ts ->
                            Instant.ofEpochMilli(ts).atZone(zone).toLocalDate().toEpochDay()
                        }
                    )

                    history = UsageEventAggregator.pruneOldDays(agg.updatedHistory, today)
                    if (agg.newLaunchesRecorded > 0 || agg.newLastSyncedTs > lastSynced || history != initialHistory) {
                        historyStore.save(history)
                    }
                    if (agg.newLaunchesRecorded > 0 || agg.newLastSyncedTs > lastSynced) {
                        prefs.lastSyncedEventTs = agg.newLastSyncedTs
                        prefs.lastForegroundPkg = agg.newLastForegroundPkg
                        prefs.pendingLauncherLaunch = agg.newPendingLauncherLaunch
                    }
                    if (agg.newDirectLaunchDedupPkg == null ||
                        now - agg.newDirectLaunchDedupTs > UsageEventAggregator.DIRECT_LAUNCH_DEDUP_WINDOW_MS
                    ) {
                        if (prefs.lastDirectLaunchPkg != null || prefs.lastDirectLaunchTs != 0L) {
                            prefs.lastDirectLaunchPkg = null
                            prefs.lastDirectLaunchTs = 0L
                        }
                    } else {
                        prefs.lastDirectLaunchPkg = agg.newDirectLaunchDedupPkg
                        prefs.lastDirectLaunchTs = agg.newDirectLaunchDedupTs
                    }
                    if (prefs.firstTrackedDay < 0L) {
                        val earliestDay = history.values
                            .flatMap { it.dailyCounts.keys }
                            .minOrNull() ?: today
                        prefs.firstTrackedDay = earliestDay
                    }
                }

                val statsList = usm.queryUsageStats(
                    UsageStatsManager.INTERVAL_MONTHLY,
                    now - THIRTY_DAYS_MS,
                    now
                )
                if (statsList != null) {
                    for (st in statsList) {
                        val pkg = st.packageName ?: continue
                        val prev = monthlyFallback[pkg]
                        val fgMs = st.totalTimeInForeground + (prev?.totalTimeForegroundMs ?: 0L)
                        val lastUsed = max(st.lastTimeUsed, prev?.lastTimeUsedMs ?: 0L)
                        monthlyFallback[pkg] = MonthlyUsageFallback(fgMs, lastUsed)
                    }
                }
            }
        }

        val firstDay = prefs.firstTrackedDay
        val trackedDays = if (firstDay >= 0L) {
            (today - firstDay + 1L).toInt().coerceAtLeast(1)
        } else {
            0
        }

        val effectiveConfig = if (includeDrawerHidden) {
            val drawerHiddenPkgs = DrawerStore(context).loadConfig().hiddenAppKeys
                .map { it.substringBefore('/') }
                .filter { it.isNotBlank() }
                .toSet()
            if (drawerHiddenPkgs.isEmpty()) {
                config
            } else {
                config.copy(hiddenPackages = config.hiddenPackages + drawerHiddenPkgs)
            }
        } else {
            config
        }

        return FrequentAppsRanker.rank(
            installedApps = installed,
            history = history,
            monthlyFallback = monthlyFallback,
            todayEpochDay = today,
            trackedDays = trackedDays,
            config = effectiveConfig,
            selfPackage = context.packageName,
            launcherPackages = launcherPackages,
            collapsedCount = collapsedCount
        )
    }

    fun recordDirectLaunch(packageName: String) = synchronized(SYNC_LOCK) {
        val now = System.currentTimeMillis()
        val zone = ZoneId.systemDefault()
        val today = LocalDate.now(zone).toEpochDay()
        val current = historyStore.load().toMutableMap()
        val existing = current[packageName] ?: DailyAppHistory()
        val updatedDays = existing.dailyCounts.toMutableMap()
        updatedDays[today] = (updatedDays[today] ?: 0) + 1
        current[packageName] = DailyAppHistory(
            dailyCounts = updatedDays,
            lastLaunchMs = now
        )
        historyStore.save(UsageEventAggregator.pruneOldDays(current, today))
        prefs.lastDirectLaunchPkg = packageName
        prefs.lastDirectLaunchTs = now
        prefs.lastForegroundPkg = packageName
        prefs.pendingLauncherLaunch = false
    }

    companion object {
        private val SYNC_LOCK = Any()
        private const val FOURTEEN_DAYS_MS = 14L * 86_400_000L
        private const val THIRTY_DAYS_MS = 30L * 86_400_000L
    }
}
