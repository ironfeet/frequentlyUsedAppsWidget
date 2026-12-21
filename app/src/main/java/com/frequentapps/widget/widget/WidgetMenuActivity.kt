package com.frequentapps.widget.widget

import android.content.Intent
import android.os.Bundle
import android.view.Gravity
import android.view.View
import android.view.WindowManager
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.TextView
import androidx.appcompat.app.AppCompatActivity
import com.frequentapps.widget.FrequentAppsApp
import com.frequentapps.widget.R
import com.frequentapps.widget.data.PrefsStore
import com.frequentapps.widget.ui.MainActivity
import kotlinx.coroutines.launch

/**
 * Floating overflow menu matching Microsoft Launcher's top-right popup menu.
 */
class WidgetMenuActivity : AppCompatActivity() {

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(R.layout.activity_widget_menu)

        val prefs = PrefsStore(this)
        val config = prefs.loadConfig()
        val isDark = FrequentAppsWidgetProvider.isDarkTheme(this, config.themeMode)

        window?.apply {
            setLayout(
                WindowManager.LayoutParams.WRAP_CONTENT,
                WindowManager.LayoutParams.WRAP_CONTENT
            )
            attributes = attributes.apply {
                gravity = Gravity.TOP or Gravity.END
                val dm = resources.displayMetrics
                val defaultEnd = resources.getDimensionPixelOffset(R.dimen.menu_offset_end)
                val defaultTop = resources.getDimensionPixelOffset(R.dimen.menu_offset_top)
                val bounds = intent?.sourceBounds
                if (bounds != null && !bounds.isEmpty) {
                    val approxHeightPx = (220 * dm.density).toInt()
                    x = (dm.widthPixels - bounds.right).coerceAtLeast(defaultEnd)
                    y = bounds.bottom.coerceIn(0, (dm.heightPixels - approxHeightPx).coerceAtLeast(0))
                } else {
                    x = defaultEnd
                    y = defaultTop
                }
            }
        }
        setFinishOnTouchOutside(true)

        val card = findViewById<LinearLayout>(R.id.menu_card)
        val tvReverse = findViewById<TextView>(R.id.tv_menu_reverse)
        val ivReverseCheck = findViewById<ImageView>(R.id.iv_reverse_check)
        val tvShowLess = findViewById<TextView>(R.id.tv_menu_show_less)
        val tvRefresh = findViewById<TextView>(R.id.tv_menu_refresh)
        val tvSettings = findViewById<TextView>(R.id.tv_menu_settings)

        card.setBackgroundResource(
            if (isDark) R.drawable.bg_menu_popup_dark else R.drawable.bg_menu_popup_light
        )
        val textColor = if (isDark) {
            FrequentAppsWidgetProvider.COLOR_TEXT_DARK_THEME
        } else {
            FrequentAppsWidgetProvider.COLOR_TEXT_LIGHT_THEME
        }
        tvReverse.setTextColor(textColor)
        ivReverseCheck.setColorFilter(textColor)
        tvShowLess.setTextColor(textColor)
        tvRefresh.setTextColor(textColor)
        tvSettings.setTextColor(textColor)

        ivReverseCheck.visibility = if (config.reverseOrder) View.VISIBLE else View.INVISIBLE
        tvShowLess.setText(
            if (config.showLess) R.string.menu_show_more else R.string.menu_show_less
        )

        findViewById<View>(R.id.row_reverse_order).setOnClickListener {
            prefs.updateConfig { it.copy(reverseOrder = !it.reverseOrder) }
            val appCtx = applicationContext
            FrequentAppsApp.appScope.launch {
                FrequentAppsWidgetProvider.refreshAll(appCtx, syncUsage = false)
            }
            finish()
        }

        findViewById<View>(R.id.row_show_less).setOnClickListener {
            prefs.updateConfig { it.copy(showLess = !it.showLess) }
            val appCtx = applicationContext
            FrequentAppsApp.appScope.launch {
                FrequentAppsWidgetProvider.refreshAll(appCtx, syncUsage = false)
            }
            finish()
        }

        findViewById<View>(R.id.row_refresh).setOnClickListener {
            val appCtx = applicationContext
            FrequentAppsApp.appScope.launch {
                FrequentAppsWidgetProvider.refreshAll(appCtx, syncUsage = true)
            }
            finish()
        }

        findViewById<View>(R.id.row_settings).setOnClickListener {
            startActivity(
                Intent(this, MainActivity::class.java).apply {
                    addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP)
                }
            )
            finish()
        }
    }
}
