package com.frequentapps.widget.widget

import android.app.Activity
import android.content.ComponentName
import android.content.Intent
import android.os.Build
import android.os.Bundle
import com.frequentapps.widget.FrequentAppsApp
import com.frequentapps.widget.data.UsageRepository
import kotlinx.coroutines.launch

/**
 * Transparent trampoline activity that launches the tapped app immediately,
 * records the direct launch for instant ranking updates, and refreshes all widgets.
 */
class LaunchProxyActivity : Activity() {

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)

        val packageName = intent?.getStringExtra(EXTRA_PACKAGE_NAME)
        val activityName = intent?.getStringExtra(EXTRA_ACTIVITY_NAME)

        if (!packageName.isNullOrBlank()) {
            val launchIntent = packageManager.getLaunchIntentForPackage(packageName)
                ?: if (!activityName.isNullOrBlank()) {
                    Intent(Intent.ACTION_MAIN).apply {
                        addCategory(Intent.CATEGORY_LAUNCHER)
                        component = ComponentName(packageName, activityName)
                    }
                } else {
                    null
                }

            if (launchIntent != null) {
                launchIntent.addFlags(
                    Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_RESET_TASK_IF_NEEDED
                )
                runCatching { startActivity(launchIntent) }
            }

            val appCtx = applicationContext
            FrequentAppsApp.appScope.launch {
                UsageRepository(appCtx).recordDirectLaunch(packageName)
                FrequentAppsWidgetProvider.refreshAll(appCtx, syncUsage = false)
            }
        }

        finish()
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE) {
            overrideActivityTransition(OVERRIDE_TRANSITION_CLOSE, 0, 0)
        } else {
            @Suppress("DEPRECATION")
            overridePendingTransition(0, 0)
        }
    }

    companion object {
        const val EXTRA_PACKAGE_NAME = "extra_package_name"
        const val EXTRA_ACTIVITY_NAME = "extra_activity_name"
    }
}
