package com.frequentapps.widget

import android.app.Application
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.os.Build
import com.frequentapps.widget.widget.FrequentAppsWidgetProvider
import com.frequentapps.widget.widget.IconCache
import com.frequentapps.widget.widget.UsageSyncWorker
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch

class FrequentAppsApp : Application() {

    private val dynamicReceiver = object : BroadcastReceiver() {
        override fun onReceive(context: Context, intent: Intent) {
            val appCtx = context.applicationContext
            when (intent.action) {
                Intent.ACTION_USER_PRESENT -> {
                    val pending = goAsync()
                    appScope.launch {
                        try {
                            FrequentAppsWidgetProvider.refreshAll(appCtx, syncUsage = true)
                        } finally {
                            pending.finish()
                        }
                    }
                }
                Intent.ACTION_PACKAGE_ADDED,
                Intent.ACTION_PACKAGE_REMOVED,
                Intent.ACTION_PACKAGE_CHANGED -> {
                    val pkg = intent.data?.schemeSpecificPart
                    if (pkg != null) IconCache.evict(pkg) else IconCache.clear()
                    val pending = goAsync()
                    appScope.launch {
                        try {
                            FrequentAppsWidgetProvider.refreshAll(appCtx, syncUsage = true)
                        } finally {
                            pending.finish()
                        }
                    }
                }
            }
        }
    }

    override fun onCreate() {
        super.onCreate()
        UsageSyncWorker.schedule(this)

        val userFilter = IntentFilter(Intent.ACTION_USER_PRESENT)
        val pkgFilter = IntentFilter().apply {
            addAction(Intent.ACTION_PACKAGE_ADDED)
            addAction(Intent.ACTION_PACKAGE_REMOVED)
            addAction(Intent.ACTION_PACKAGE_CHANGED)
            addDataScheme("package")
        }

        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            registerReceiver(dynamicReceiver, userFilter, RECEIVER_NOT_EXPORTED)
            registerReceiver(dynamicReceiver, pkgFilter, RECEIVER_NOT_EXPORTED)
        } else {
            @Suppress("UnspecifiedRegisterReceiverFlag")
            registerReceiver(dynamicReceiver, userFilter)
            @Suppress("UnspecifiedRegisterReceiverFlag")
            registerReceiver(dynamicReceiver, pkgFilter)
        }
    }

    companion object {
        val appScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    }
}
