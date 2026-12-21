package com.frequentapps.widget.widget

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import com.frequentapps.widget.FrequentAppsApp
import kotlinx.coroutines.launch

class SystemEventReceiver : BroadcastReceiver() {

    override fun onReceive(context: Context, intent: Intent) {
        when (intent.action) {
            Intent.ACTION_BOOT_COMPLETED,
            Intent.ACTION_MY_PACKAGE_REPLACED -> {
                UsageSyncWorker.schedule(context)
                val pending = goAsync()
                FrequentAppsApp.appScope.launch {
                    try {
                        FrequentAppsWidgetProvider.refreshAll(context, syncUsage = true)
                    } finally {
                        pending.finish()
                    }
                }
            }
        }
    }
}
