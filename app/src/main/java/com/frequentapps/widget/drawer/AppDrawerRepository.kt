package com.frequentapps.widget.drawer

import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.graphics.drawable.Drawable
import android.util.LruCache
import com.frequentapps.widget.data.UsageRepository

class AppDrawerRepository(private val context: Context) {

    private val usageRepo = UsageRepository(context)
    private val iconCache = LruCache<String, Drawable>(160)

    fun loadAllApps(): Pair<List<DrawerApp>, List<DrawerApp>> {
        val pm = context.packageManager
        val launcherPkgs = usageRepo.queryLauncherPackages()
        val rankedList = usageRepo.syncAndRankForDrawer(syncEvents = true)
        val scoreByPkg = rankedList.associate { it.packageName to it.score }

        val intent = Intent(Intent.ACTION_MAIN).apply {
            addCategory(Intent.CATEGORY_LAUNCHER)
        }
        val resolveInfos = pm.queryIntentActivities(intent, PackageManager.MATCH_ALL)
        val installTimeCache = HashMap<String, Long>()
        val seenKeys = HashSet<String>(resolveInfos.size)
        val allApps = ArrayList<DrawerApp>(resolveInfos.size)

        for (ri in resolveInfos) {
            val ai = ri.activityInfo ?: continue
            val pkg = ai.packageName ?: continue
            val act = ai.name ?: continue
            if (pkg == context.packageName || pkg in launcherPkgs) continue

            val key = "$pkg/$act"
            if (!seenKeys.add(key)) continue

            val label = ri.loadLabel(pm)?.toString()?.trim().orEmpty().ifEmpty { pkg }
            val installMs = installTimeCache.getOrPut(pkg) {
                runCatching { pm.getPackageInfo(pkg, 0).firstInstallTime }.getOrDefault(0L)
            }

            allApps += DrawerApp(
                packageName = pkg,
                activityName = act,
                label = label,
                firstInstallTimeMs = installMs,
                isPrivateSpace = false,
                usageScore = scoreByPkg[pkg] ?: 0.0
            )
        }

        val appByPkg = allApps.distinctBy { it.packageName }.associateBy { it.packageName }
        val frequentApps = rankedList.mapNotNull { ranked ->
            appByPkg[ranked.packageName]
        }

        return Pair(allApps, frequentApps)
    }

    fun getIcon(app: DrawerApp): Drawable {
        val cacheKey = if (app.isPrivateSpace) "ps:${app.key}" else app.key
        iconCache.get(cacheKey)?.let { return it }

        val drawable = if (app.isPrivateSpace) {
            PrivateSpaceHelper.getPrivateIcon(context, app.packageName, app.activityName)
                ?: context.packageManager.defaultActivityIcon
        } else {
            val pm = context.packageManager
            runCatching {
                pm.getActivityIcon(android.content.ComponentName(app.packageName, app.activityName))
            }.getOrElse {
                runCatching { pm.getApplicationIcon(app.packageName) }
                    .getOrElse { pm.defaultActivityIcon }
            }
        }
        iconCache.put(cacheKey, drawable)
        return drawable
    }

    fun evictPackage(pkg: String?) {
        FolderIconRenderer.clearCache()
        if (pkg == null) {
            iconCache.evictAll()
        } else {
            iconCache.snapshot().keys
                .filter { it.startsWith("$pkg/") || it.startsWith("ps:$pkg/") }
                .forEach { iconCache.remove(it) }
        }
    }
}
