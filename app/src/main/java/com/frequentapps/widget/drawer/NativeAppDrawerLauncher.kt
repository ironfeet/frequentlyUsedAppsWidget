package com.frequentapps.widget.drawer

import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager

/**
 * Triggers Pixel UI's (or the current default launcher's) native All Apps drawer
 * using [Intent.ACTION_ALL_APPS].
 */
object NativeAppDrawerLauncher {

    const val PIXEL_LAUNCHER_PACKAGE = "com.google.android.apps.nexuslauncher"
    const val LAUNCH_FLAGS = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_SINGLE_TOP

    fun resolveCandidatePackages(defaultHomePackage: String?, selfPackage: String): List<String?> {
        val candidates = ArrayList<String?>(3)
        val home = defaultHomePackage?.trim().orEmpty()
        if (home.isNotEmpty() && home != selfPackage) {
            candidates += home
        }
        if (PIXEL_LAUNCHER_PACKAGE != selfPackage && PIXEL_LAUNCHER_PACKAGE !in candidates) {
            candidates += PIXEL_LAUNCHER_PACKAGE
        }
        candidates += null
        return candidates
    }

    fun open(context: Context): Boolean {
        val pm = context.packageManager
        val defaultHomePkg = runCatching {
            val homeIntent = Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_HOME)
            pm.resolveActivity(homeIntent, PackageManager.MATCH_DEFAULT_ONLY)?.activityInfo?.packageName
        }.getOrNull()

        val selfPkg = context.packageName
        for (candidatePkg in resolveCandidatePackages(defaultHomePkg, selfPkg)) {
            if (tryStartAllApps(context, pm, candidatePkg, useHomeCategory = true, selfPkg = selfPkg)) {
                return true
            }
            if (tryStartAllApps(context, pm, candidatePkg, useHomeCategory = false, selfPkg = selfPkg)) {
                return true
            }
        }
        return false
    }

    private fun tryStartAllApps(
        context: Context,
        pm: PackageManager,
        targetPackage: String?,
        useHomeCategory: Boolean,
        selfPkg: String
    ): Boolean {
        val queryIntent = Intent(Intent.ACTION_ALL_APPS).apply {
            if (useHomeCategory) addCategory(Intent.CATEGORY_HOME)
            if (!targetPackage.isNullOrEmpty()) setPackage(targetPackage)
        }
        val resolved = runCatching {
            pm.resolveActivity(queryIntent, PackageManager.MATCH_DEFAULT_ONLY)
                ?: pm.resolveActivity(queryIntent, 0)
        }.getOrNull()
        val info = resolved?.activityInfo ?: return false
        if (info.packageName == selfPkg) return false

        val launchIntent = Intent(Intent.ACTION_ALL_APPS).apply {
            if (useHomeCategory) addCategory(Intent.CATEGORY_HOME)
            component = ComponentName(info.packageName, info.name)
            addFlags(LAUNCH_FLAGS)
        }
        return runCatching {
            context.startActivity(launchIntent)
            true
        }.getOrDefault(false)
    }
}
