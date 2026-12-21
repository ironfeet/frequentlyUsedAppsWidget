package com.frequentapps.widget.widget

import android.app.PendingIntent
import android.appwidget.AppWidgetManager
import android.appwidget.AppWidgetProvider
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.res.Configuration
import android.graphics.drawable.Icon
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.util.SizeF
import android.view.View
import android.widget.RemoteViews
import com.frequentapps.widget.FrequentAppsApp
import com.frequentapps.widget.R
import com.frequentapps.widget.data.PrefsStore
import com.frequentapps.widget.data.UsageRepository
import com.frequentapps.widget.model.RankedApp
import com.frequentapps.widget.model.ThemeMode
import com.frequentapps.widget.model.WidgetConfig
import com.frequentapps.widget.ranking.WidgetLayoutCalculator
import com.frequentapps.widget.ui.MainActivity
import kotlinx.coroutines.launch

class FrequentAppsWidgetProvider : AppWidgetProvider() {

    override fun onUpdate(
        context: Context,
        appWidgetManager: AppWidgetManager,
        appWidgetIds: IntArray
    ) {
        val appCtx = context.applicationContext
        val ids = appWidgetIds.copyOf()
        val pending = goAsync()
        FrequentAppsApp.appScope.launch {
            try {
                val mgr = AppWidgetManager.getInstance(appCtx)
                val prefs = PrefsStore(appCtx)
                val config = prefs.loadConfig()
                val hasAccess = UsageRepository(appCtx).hasUsageAccess()
                for (appWidgetId in ids) {
                    val opts = mgr.getAppWidgetOptions(appWidgetId)
                    val dims = resolveOrientationDimensions(
                        opts = opts,
                        fallbackWidthDp = prefs.getWidgetWidthDp(appWidgetId),
                        fallbackHeightDp = prefs.getWidgetHeightDp(appWidgetId)
                    )
                    if (dims.portraitWidthDp > 0) prefs.setWidgetWidthDp(appWidgetId, dims.portraitWidthDp)
                    if (dims.portraitHeightDp > 0) prefs.setWidgetHeightDp(appWidgetId, dims.portraitHeightDp)
                    updateSingleWidget(
                        context = appCtx,
                        appWidgetManager = mgr,
                        appWidgetId = appWidgetId,
                        config = config,
                        storedWidthDp = dims.portraitWidthDp,
                        storedHeightDp = dims.portraitHeightDp,
                        hasUsageAccess = hasAccess
                    )
                }
            } finally {
                pending.finish()
            }
        }
    }

    override fun onAppWidgetOptionsChanged(
        context: Context,
        appWidgetManager: AppWidgetManager,
        appWidgetId: Int,
        newOptions: Bundle
    ) {
        val appCtx = context.applicationContext
        val optsCopy = Bundle(newOptions)
        val pending = goAsync()
        FrequentAppsApp.appScope.launch {
            try {
                val mgr = AppWidgetManager.getInstance(appCtx)
                val prefs = PrefsStore(appCtx)
                val dims = resolveOrientationDimensions(
                    opts = optsCopy,
                    fallbackWidthDp = prefs.getWidgetWidthDp(appWidgetId),
                    fallbackHeightDp = prefs.getWidgetHeightDp(appWidgetId)
                )
                if (dims.portraitWidthDp > 0) prefs.setWidgetWidthDp(appWidgetId, dims.portraitWidthDp)
                if (dims.portraitHeightDp > 0) prefs.setWidgetHeightDp(appWidgetId, dims.portraitHeightDp)
                val config = prefs.loadConfig()
                val hasAccess = UsageRepository(appCtx).hasUsageAccess()
                updateSingleWidget(
                    context = appCtx,
                    appWidgetManager = mgr,
                    appWidgetId = appWidgetId,
                    config = config,
                    storedWidthDp = dims.portraitWidthDp,
                    storedHeightDp = dims.portraitHeightDp,
                    hasUsageAccess = hasAccess
                )
            } finally {
                pending.finish()
            }
        }
    }

    override fun onDeleted(context: Context, appWidgetIds: IntArray) {
        val prefs = PrefsStore(context)
        for (id in appWidgetIds) {
            prefs.removeWidgetWidthDp(id)
            prefs.removeWidgetHeightDp(id)
        }
    }

    override fun onReceive(context: Context, intent: Intent) {
        super.onReceive(context, intent)
        val appCtx = context.applicationContext
        when (intent.action) {
            ACTION_REFRESH -> {
                val pending = goAsync()
                FrequentAppsApp.appScope.launch {
                    try {
                        refreshAll(appCtx, syncUsage = true)
                    } finally {
                        pending.finish()
                    }
                }
            }
            ACTION_TOGGLE_REVERSE -> {
                val pending = goAsync()
                FrequentAppsApp.appScope.launch {
                    try {
                        PrefsStore(appCtx).updateConfig { it.copy(reverseOrder = !it.reverseOrder) }
                        refreshAll(appCtx, syncUsage = false)
                    } finally {
                        pending.finish()
                    }
                }
            }
            ACTION_TOGGLE_SHOW_LESS -> {
                val pending = goAsync()
                FrequentAppsApp.appScope.launch {
                    try {
                        PrefsStore(appCtx).updateConfig { it.copy(showLess = !it.showLess) }
                        refreshAll(appCtx, syncUsage = false)
                    } finally {
                        pending.finish()
                    }
                }
            }
        }
    }

    companion object {
        const val ACTION_REFRESH = "com.frequentapps.widget.ACTION_REFRESH"
        const val ACTION_TOGGLE_REVERSE = "com.frequentapps.widget.ACTION_TOGGLE_REVERSE"
        const val ACTION_TOGGLE_SHOW_LESS = "com.frequentapps.widget.ACTION_TOGGLE_SHOW_LESS"

        const val COLOR_TEXT_DARK_THEME = 0xFFF2F2F2.toInt()
        const val COLOR_TEXT_LIGHT_THEME = 0xFF1B1B1B.toInt()
        const val COLOR_SUB_DARK_THEME = 0xFFB8B9B6.toInt()
        const val COLOR_SUB_LIGHT_THEME = 0xFF5C5D5B.toInt()

        fun isDarkTheme(context: Context, mode: ThemeMode): Boolean = when (mode) {
            ThemeMode.DARK -> true
            ThemeMode.LIGHT -> false
            ThemeMode.SYSTEM -> {
                val mask = context.resources.configuration.uiMode and Configuration.UI_MODE_NIGHT_MASK
                mask == Configuration.UI_MODE_NIGHT_YES
            }
        }

        fun layoutForColumns(columns: Int): Int = when (columns) {
            3 -> R.layout.widget_frequent_apps_cols_3
            4 -> R.layout.widget_frequent_apps_cols_4
            6 -> R.layout.widget_frequent_apps_cols_6
            7 -> R.layout.widget_frequent_apps_cols_7
            else -> R.layout.widget_frequent_apps_cols_5
        }

        fun resolveOrientationDimensions(
            opts: Bundle,
            fallbackWidthDp: Int = 0,
            fallbackHeightDp: Int = 0
        ): WidgetLayoutCalculator.OrientationDimensions =
            WidgetLayoutCalculator.resolveOrientationDimensions(
                minWidthDp = opts.getInt(AppWidgetManager.OPTION_APPWIDGET_MIN_WIDTH, 0),
                maxWidthDp = opts.getInt(AppWidgetManager.OPTION_APPWIDGET_MAX_WIDTH, 0),
                minHeightDp = opts.getInt(AppWidgetManager.OPTION_APPWIDGET_MIN_HEIGHT, 0),
                maxHeightDp = opts.getInt(AppWidgetManager.OPTION_APPWIDGET_MAX_HEIGHT, 0),
                fallbackWidthDp = fallbackWidthDp,
                fallbackHeightDp = fallbackHeightDp
            )

        fun updateSingleWidget(
            context: Context,
            appWidgetManager: AppWidgetManager,
            appWidgetId: Int,
            config: WidgetConfig,
            storedWidthDp: Int,
            storedHeightDp: Int,
            hasUsageAccess: Boolean
        ) {
            val opts = appWidgetManager.getAppWidgetOptions(appWidgetId)
            val dims = resolveOrientationDimensions(
                opts = opts,
                fallbackWidthDp = storedWidthDp,
                fallbackHeightDp = storedHeightDp
            )
            val prefs = PrefsStore(context)
            if (dims.portraitWidthDp > 0) prefs.setWidgetWidthDp(appWidgetId, dims.portraitWidthDp)
            if (dims.portraitHeightDp > 0) prefs.setWidgetHeightDp(appWidgetId, dims.portraitHeightDp)

            val hasDistinctLandscape = dims.landscapeWidthDp > 0 &&
                dims.landscapeHeightDp > 0 &&
                (dims.landscapeWidthDp != dims.portraitWidthDp ||
                    dims.landscapeHeightDp != dims.portraitHeightDp)

            val baseRankedForStatic = if (!config.scrollable) {
                val pCols = WidgetLayoutCalculator.resolveColumns(dims.portraitWidthDp, config.columnsMode)
                val pRows = WidgetLayoutCalculator.resolveVisibleRows(
                    heightDp = dims.portraitHeightDp,
                    showHeader = config.showHeader,
                    showLess = config.showLess,
                    showLabels = config.showLabels
                )
                val pMax = (pCols * pRows).coerceAtMost(config.maxApps)
                val lMax = if (hasDistinctLandscape) {
                    val lCols = WidgetLayoutCalculator.resolveColumns(dims.landscapeWidthDp, config.columnsMode)
                    val lRows = WidgetLayoutCalculator.resolveVisibleRows(
                        heightDp = dims.landscapeHeightDp,
                        showHeader = config.showHeader,
                        showLess = config.showLess,
                        showLabels = config.showLabels
                    )
                    (lCols * lRows).coerceAtMost(config.maxApps)
                } else {
                    0
                }
                val maxNeeded = maxOf(pMax, lMax).coerceAtLeast(1)
                UsageRepository(context).syncAndRank(
                    config = config.copy(reverseOrder = false, maxApps = maxNeeded),
                    collapsedCount = maxNeeded,
                    syncEvents = false
                )
            } else {
                null
            }

            val portraitViews = buildOrientationViews(
                context = context,
                appWidgetId = appWidgetId,
                config = config,
                widthDp = dims.portraitWidthDp,
                heightDp = dims.portraitHeightDp,
                hasUsageAccess = hasUsageAccess,
                orientationTag = "p",
                requestCodeBase = 5000,
                baseRankedForStatic = baseRankedForStatic
            )

            val combinedViews = if (hasDistinctLandscape) {
                val landscapeViews = buildOrientationViews(
                    context = context,
                    appWidgetId = appWidgetId,
                    config = config,
                    widthDp = dims.landscapeWidthDp,
                    heightDp = dims.landscapeHeightDp,
                    hasUsageAccess = hasUsageAccess,
                    orientationTag = "l",
                    requestCodeBase = 50000,
                    baseRankedForStatic = baseRankedForStatic
                )
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S &&
                    dims.portraitWidthDp > 0 && dims.portraitHeightDp > 0
                ) {
                    RemoteViews(
                        mapOf(
                            SizeF(dims.portraitWidthDp.toFloat(), dims.portraitHeightDp.toFloat()) to portraitViews,
                            SizeF(dims.landscapeWidthDp.toFloat(), dims.landscapeHeightDp.toFloat()) to landscapeViews
                        )
                    )
                } else {
                    @Suppress("DEPRECATION")
                    RemoteViews(landscapeViews, portraitViews)
                }
            } else {
                portraitViews
            }

            appWidgetManager.updateAppWidget(appWidgetId, combinedViews)
            if (config.scrollable) {
                @Suppress("DEPRECATION")
                appWidgetManager.notifyAppWidgetViewDataChanged(appWidgetId, R.id.grid_apps)
            }
        }

        private fun buildOrientationViews(
            context: Context,
            appWidgetId: Int,
            config: WidgetConfig,
            widthDp: Int,
            heightDp: Int,
            hasUsageAccess: Boolean,
            orientationTag: String,
            requestCodeBase: Int,
            baseRankedForStatic: List<RankedApp>?
        ): RemoteViews {
            val columns = WidgetLayoutCalculator.resolveColumns(widthDp, config.columnsMode)
            val layoutId = layoutForColumns(columns)

            val isDark = isDarkTheme(context, config.themeMode)
            val cardRgb = WidgetLayoutCalculator.resolveCardRgb(isDark)
            val alpha = WidgetLayoutCalculator.resolveAlpha(config.opacityPercent)
            val primaryTextColor = if (isDark) COLOR_TEXT_DARK_THEME else COLOR_TEXT_LIGHT_THEME
            val secondaryTextColor = if (isDark) COLOR_SUB_DARK_THEME else COLOR_SUB_LIGHT_THEME

            return RemoteViews(context.packageName, layoutId).apply {
                setInt(R.id.widget_bg_image, "setColorFilter", cardRgb)
                setInt(R.id.widget_bg_image, "setImageAlpha", alpha)

                setViewVisibility(R.id.widget_header, if (config.showHeader) View.VISIBLE else View.GONE)
                setTextColor(R.id.tv_widget_title, primaryTextColor)
                setInt(R.id.btn_widget_menu, "setColorFilter", primaryTextColor)

                val menuIntent = Intent(context, WidgetMenuActivity::class.java).apply {
                    putExtra(AppWidgetManager.EXTRA_APPWIDGET_ID, appWidgetId)
                    addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP)
                    data = Uri.parse("frequentapps://menu/$appWidgetId")
                }
                val menuPi = PendingIntent.getActivity(
                    context,
                    appWidgetId + 1000,
                    menuIntent,
                    PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
                )
                setOnClickPendingIntent(R.id.btn_widget_menu, menuPi)

                if (!hasUsageAccess) {
                    setViewVisibility(R.id.btn_grant_usage, View.VISIBLE)
                    val settingsIntent = Intent(context, MainActivity::class.java).apply {
                        addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP)
                    }
                    val settingsPi = PendingIntent.getActivity(
                        context,
                        2000,
                        settingsIntent,
                        PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
                    )
                    setOnClickPendingIntent(R.id.btn_grant_usage, settingsPi)
                } else {
                    setViewVisibility(R.id.btn_grant_usage, View.GONE)
                }

                setTextColor(R.id.tv_empty_state, secondaryTextColor)

                if (config.scrollable) {
                    setViewVisibility(R.id.grid_apps, View.VISIBLE)
                    setViewVisibility(R.id.static_grid_container, View.GONE)
                    removeAllViews(R.id.static_grid_container)

                    val svcIntent = Intent(context, FrequentAppsRemoteViewsService::class.java).apply {
                        putExtra(AppWidgetManager.EXTRA_APPWIDGET_ID, appWidgetId)
                        data = Uri.parse("frequentapps://widget/$appWidgetId")
                    }
                    @Suppress("DEPRECATION")
                    setRemoteAdapter(R.id.grid_apps, svcIntent)
                    setEmptyView(R.id.grid_apps, R.id.tv_empty_state)

                    val launchTemplateIntent = Intent(context, LaunchProxyActivity::class.java)
                    val launchTemplatePi = PendingIntent.getActivity(
                        context,
                        appWidgetId + 3000,
                        launchTemplateIntent,
                        PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_MUTABLE
                    )
                    setPendingIntentTemplate(R.id.grid_apps, launchTemplatePi)
                } else {
                    setViewVisibility(R.id.grid_apps, View.GONE)
                    setViewVisibility(R.id.static_grid_container, View.VISIBLE)
                    removeAllViews(R.id.static_grid_container)

                    val visibleRows = WidgetLayoutCalculator.resolveVisibleRows(
                        heightDp = heightDp,
                        showHeader = config.showHeader,
                        showLess = config.showLess,
                        showLabels = config.showLabels
                    )
                    val maxStaticCount = (columns * visibleRows).coerceAtMost(config.maxApps)
                    val slice = baseRankedForStatic.orEmpty().take(maxStaticCount)
                    val ranked = if (config.reverseOrder) slice.reversed() else slice

                    setViewVisibility(
                        R.id.tv_empty_state,
                        if (ranked.isEmpty()) View.VISIBLE else View.GONE
                    )

                    val rowLayoutId = if (config.showLabels) {
                        R.layout.widget_static_row
                    } else {
                        R.layout.widget_static_row_compact
                    }
                    val rowsToDraw = ((ranked.size + columns - 1) / columns).coerceAtMost(visibleRows)
                    for (r in 0 until rowsToDraw) {
                        val rowView = RemoteViews(context.packageName, rowLayoutId)
                        for (c in 0 until columns) {
                            val idx = r * columns + c
                            if (idx < ranked.size) {
                                val item = ranked[idx]
                                val iconBytes = IconCache.getIconPngBytes(context, item.packageName)
                                val cellView = RemoteViews(
                                    context.packageName,
                                    R.layout.widget_app_item_static
                                ).apply {
                                    setImageViewIcon(
                                        R.id.iv_app_icon,
                                        Icon.createWithData(iconBytes, 0, iconBytes.size)
                                    )
                                    setTextViewText(R.id.tv_app_label, item.label)
                                    setTextColor(R.id.tv_app_label, primaryTextColor)
                                    setViewVisibility(
                                        R.id.tv_app_label,
                                        if (config.showLabels) View.VISIBLE else View.GONE
                                    )
                                    setContentDescription(R.id.widget_app_item_root, item.label)

                                    val launchIntent = Intent(context, LaunchProxyActivity::class.java).apply {
                                        putExtra(LaunchProxyActivity.EXTRA_PACKAGE_NAME, item.packageName)
                                        putExtra(LaunchProxyActivity.EXTRA_ACTIVITY_NAME, item.activityName)
                                        data = Uri.parse("frequentapps://launch/$orientationTag/$appWidgetId/${item.packageName}/$idx")
                                    }
                                    val cellPi = PendingIntent.getActivity(
                                        context,
                                        requestCodeBase + appWidgetId * 100 + idx,
                                        launchIntent,
                                        PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
                                    )
                                    setOnClickPendingIntent(R.id.widget_app_item_root, cellPi)
                                }
                                rowView.addView(rowRootId(rowView), cellView)
                            } else {
                                rowView.addView(
                                    rowRootId(rowView),
                                    RemoteViews(context.packageName, R.layout.widget_static_spacer)
                                )
                            }
                        }
                        addView(R.id.static_grid_container, rowView)
                    }
                }

                setViewVisibility(R.id.btn_show_more, if (config.showLess) View.VISIBLE else View.GONE)
                setTextColor(R.id.btn_show_more, secondaryTextColor)
                val toggleMoreIntent = Intent(context, FrequentAppsWidgetProvider::class.java).apply {
                    action = ACTION_TOGGLE_SHOW_LESS
                }
                val toggleMorePi = PendingIntent.getBroadcast(
                    context,
                    4000,
                    toggleMoreIntent,
                    PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
                )
                setOnClickPendingIntent(R.id.btn_show_more, toggleMorePi)
            }
        }

        private fun rowRootId(@Suppress("UNUSED_PARAMETER") rowView: RemoteViews): Int =
            R.id.widget_static_row_root

        fun refreshAll(context: Context, syncUsage: Boolean = true) {
            val appCtx = context.applicationContext
            val manager = AppWidgetManager.getInstance(appCtx)
            val component = ComponentName(appCtx, FrequentAppsWidgetProvider::class.java)
            val ids = manager.getAppWidgetIds(component)
            if (ids.isEmpty()) return

            val prefs = PrefsStore(appCtx)
            val config = prefs.loadConfig()
            val repo = UsageRepository(appCtx)
            val hasAccess = repo.hasUsageAccess()
            if (syncUsage && hasAccess) {
                repo.syncAndRank(config = config, syncEvents = true)
            }

            for (id in ids) {
                val widthDp = prefs.getWidgetWidthDp(id)
                val heightDp = prefs.getWidgetHeightDp(id)
                updateSingleWidget(appCtx, manager, id, config, widthDp, heightDp, hasAccess)
            }
        }
    }
}
