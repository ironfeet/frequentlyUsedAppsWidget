package com.frequentapps.widget.widget

import android.appwidget.AppWidgetManager
import android.content.Context
import android.content.Intent
import android.os.Binder
import android.view.View
import android.widget.RemoteViews
import android.widget.RemoteViewsService
import com.frequentapps.widget.R
import com.frequentapps.widget.data.PrefsStore
import com.frequentapps.widget.data.UsageRepository
import com.frequentapps.widget.model.RankedApp
import com.frequentapps.widget.ranking.WidgetLayoutCalculator

class FrequentAppsRemoteViewsService : RemoteViewsService() {

    override fun onGetViewFactory(intent: Intent): RemoteViewsFactory {
        val appWidgetId = intent.getIntExtra(
            AppWidgetManager.EXTRA_APPWIDGET_ID,
            AppWidgetManager.INVALID_APPWIDGET_ID
        )
        return FrequentAppsFactory(applicationContext, appWidgetId)
    }

    private class FrequentAppsFactory(
        private val context: Context,
        private val appWidgetId: Int
    ) : RemoteViewsFactory {

        private var items: List<RankedApp> = emptyList()
        private var showLabels: Boolean = true
        private var textColor: Int = FrequentAppsWidgetProvider.COLOR_TEXT_DARK_THEME

        override fun onCreate() = Unit

        override fun onDataSetChanged() {
            val identityToken = Binder.clearCallingIdentity()
            try {
                val prefs = PrefsStore(context)
                val config = prefs.loadConfig()
                val widthDp = prefs.getWidgetWidthDp(appWidgetId)
                val columns = WidgetLayoutCalculator.resolveColumns(widthDp, config.columnsMode)
                val collapsedCount = WidgetLayoutCalculator.collapsedCount(columns)

                showLabels = config.showLabels
                val isDark = FrequentAppsWidgetProvider.isDarkTheme(context, config.themeMode)
                textColor = if (isDark) {
                    FrequentAppsWidgetProvider.COLOR_TEXT_DARK_THEME
                } else {
                    FrequentAppsWidgetProvider.COLOR_TEXT_LIGHT_THEME
                }

                items = UsageRepository(context).syncAndRank(
                    config = config,
                    collapsedCount = collapsedCount,
                    syncEvents = true
                )
            } finally {
                Binder.restoreCallingIdentity(identityToken)
            }
        }

        override fun onDestroy() {
            items = emptyList()
        }

        override fun getCount(): Int = items.size

        override fun getViewAt(position: Int): RemoteViews {
            val item = items.getOrNull(position)
                ?: return RemoteViews(context.packageName, R.layout.widget_app_item)

            val icon = IconCache.getIcon(context, item.packageName)
            val rv = RemoteViews(context.packageName, R.layout.widget_app_item).apply {
                setImageViewBitmap(R.id.iv_app_icon, icon)
                setTextViewText(R.id.tv_app_label, item.label)
                setTextColor(R.id.tv_app_label, textColor)
                setViewVisibility(R.id.tv_app_label, if (showLabels) View.VISIBLE else View.GONE)
                setContentDescription(R.id.widget_app_item_root, item.label)

                val fillIntent = Intent().apply {
                    putExtra(LaunchProxyActivity.EXTRA_PACKAGE_NAME, item.packageName)
                    putExtra(LaunchProxyActivity.EXTRA_ACTIVITY_NAME, item.activityName)
                }
                setOnClickFillInIntent(R.id.widget_app_item_root, fillIntent)
            }
            return rv
        }

        override fun getLoadingView(): RemoteViews? = null

        override fun getViewTypeCount(): Int = 1

        override fun getItemId(position: Int): Long =
            items.getOrNull(position)?.packageName?.hashCode()?.toLong() ?: position.toLong()

        override fun hasStableIds(): Boolean = true
    }
}
