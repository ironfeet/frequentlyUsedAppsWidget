package com.frequentapps.widget.drawer

import android.app.role.RoleManager
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.pm.LauncherApps
import android.graphics.drawable.Drawable
import android.os.Build
import android.os.UserHandle
import android.os.UserManager
import android.provider.Settings

/**
 * Integrates Android 15+ Private Space (USER_TYPE_PROFILE_PRIVATE) when exposed by the OS
 * (i.e. when holding ROLE_HOME + ACCESS_HIDDEN_PROFILES), and cleanly handles Android's
 * non-default-launcher visibility boundary when Pixel Launcher holds ROLE_HOME.
 */
object PrivateSpaceHelper {

    private var cachedPrivateUserHandle: UserHandle? = null

    fun loadState(context: Context): PrivateSpaceState {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.VANILLA_ICE_CREAM) {
            return PrivateSpaceState.NotConfigured
        }

        val launcherApps = context.getSystemService(LauncherApps::class.java)
            ?: return PrivateSpaceState.NotConfigured
        val userManager = context.getSystemService(UserManager::class.java)
            ?: return PrivateSpaceState.NotConfigured

        val privateUser = findPrivateProfile(launcherApps)
        cachedPrivateUserHandle = privateUser

        if (privateUser == null) {
            val isDefaultHome = isDefaultHomeLauncher(context)
            return if (!isDefaultHome) {
                // Android 15+ hides Private Space profiles from non-default launchers.
                PrivateSpaceState.RestrictedByDefaultLauncher(hasPrivateUser = true)
            } else {
                PrivateSpaceState.NotConfigured
            }
        }

        if (userManager.isQuietModeEnabled(privateUser)) {
            return PrivateSpaceState.NativeLocked
        }

        val activities = runCatching {
            launcherApps.getActivityList(null, privateUser)
        }.getOrDefault(emptyList())

        val apps = activities.map { info ->
            DrawerApp(
                packageName = info.componentName.packageName,
                activityName = info.componentName.className,
                label = info.label?.toString()?.trim().orEmpty()
                    .ifEmpty { info.componentName.packageName },
                firstInstallTimeMs = info.firstInstallTime,
                isPrivateSpace = true
            )
        }.sortedBy { it.label.lowercase() }

        return PrivateSpaceState.NativeUnlocked(apps)
    }

    fun getPrivateIcon(context: Context, packageName: String, activityName: String): Drawable? {
        val launcherApps = context.getSystemService(LauncherApps::class.java) ?: return null
        val user = cachedPrivateUserHandle ?: findPrivateProfile(launcherApps) ?: return null
        val info = runCatching {
            launcherApps.getActivityList(packageName, user)
                .firstOrNull { it.componentName.className == activityName }
                ?: launcherApps.getActivityList(packageName, user).firstOrNull()
        }.getOrNull() ?: return null
        return runCatching { info.getBadgedIcon(0) }.getOrNull()
    }

    fun launchPrivateApp(context: Context, packageName: String, activityName: String): Boolean {
        val launcherApps = context.getSystemService(LauncherApps::class.java) ?: return false
        val user = cachedPrivateUserHandle ?: findPrivateProfile(launcherApps) ?: return false
        return runCatching {
            launcherApps.startMainActivity(
                ComponentName(packageName, activityName),
                user,
                null,
                null
            )
            true
        }.getOrDefault(false)
    }

    fun toggleLock(context: Context, lock: Boolean): Boolean {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.P) return false
        val launcherApps = context.getSystemService(LauncherApps::class.java) ?: return false
        val userManager = context.getSystemService(UserManager::class.java) ?: return false
        val user = cachedPrivateUserHandle ?: findPrivateProfile(launcherApps) ?: return false
        return runCatching {
            userManager.requestQuietModeEnabled(lock, user)
        }.getOrDefault(false)
    }

    fun openPrivateSpaceSettings(context: Context) {
        val psIntent = Intent("android.settings.PRIVATE_SPACE_SETTINGS").apply {
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }
        if (runCatching { context.startActivity(psIntent); true }.getOrDefault(false)) {
            return
        }
        val fallback = Intent(Settings.ACTION_SECURITY_SETTINGS).apply {
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }
        runCatching { context.startActivity(fallback) }
    }

    fun openDefaultHomeAppDrawer(context: Context) {
        if (NativeAppDrawerLauncher.open(context)) return
        val homeIntent = Intent(Intent.ACTION_MAIN).apply {
            addCategory(Intent.CATEGORY_HOME)
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }
        runCatching { context.startActivity(homeIntent) }
    }

    fun isDefaultHomeLauncher(context: Context): Boolean {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            val rm = context.getSystemService(RoleManager::class.java)
            if (rm != null && rm.isRoleAvailable(RoleManager.ROLE_HOME)) {
                return rm.isRoleHeld(RoleManager.ROLE_HOME)
            }
        }
        val homeIntent = Intent(Intent.ACTION_MAIN).apply { addCategory(Intent.CATEGORY_HOME) }
        val resolved = context.packageManager.resolveActivity(homeIntent, 0)
        return resolved?.activityInfo?.packageName == context.packageName
    }

    private fun findPrivateProfile(launcherApps: LauncherApps): UserHandle? {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.VANILLA_ICE_CREAM) return null
        return runCatching {
            launcherApps.profiles.firstOrNull { user ->
                launcherApps.getLauncherUserInfo(user)?.userType == UserManager.USER_TYPE_PROFILE_PRIVATE
            }
        }.getOrNull()
    }
}
