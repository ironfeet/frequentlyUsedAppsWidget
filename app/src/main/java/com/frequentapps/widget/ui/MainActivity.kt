package com.frequentapps.widget.ui

import android.appwidget.AppWidgetManager
import android.content.ComponentName
import android.content.Intent
import android.content.pm.ShortcutInfo
import android.content.pm.ShortcutManager
import android.graphics.drawable.Icon
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.provider.Settings
import android.view.View
import android.widget.Toast
import androidx.appcompat.app.AppCompatActivity
import androidx.core.content.ContextCompat
import androidx.core.view.ViewCompat
import androidx.core.view.WindowInsetsCompat
import androidx.lifecycle.lifecycleScope
import androidx.recyclerview.widget.LinearLayoutManager
import com.frequentapps.widget.R
import com.frequentapps.widget.data.PrefsStore
import com.frequentapps.widget.data.UsageRepository
import com.frequentapps.widget.databinding.ActivityMainBinding
import com.frequentapps.widget.drawer.AppDrawerActivity
import com.frequentapps.widget.drawer.DrawerConfig
import com.frequentapps.widget.drawer.DrawerIconTarget
import com.frequentapps.widget.drawer.DrawerStore
import com.frequentapps.widget.model.ThemeMode
import com.frequentapps.widget.model.WidgetConfig
import com.frequentapps.widget.ranking.WidgetLayoutCalculator
import com.frequentapps.widget.widget.FrequentAppsWidgetProvider
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

class MainActivity : AppCompatActivity(), HiddenAppsDialogFragment.Listener {

    private lateinit var binding: ActivityMainBinding
    private lateinit var prefs: PrefsStore
    private lateinit var drawerStore: DrawerStore
    private lateinit var repo: UsageRepository
    private lateinit var adapter: RankedAppAdapter

    private var appWidgetId: Int = AppWidgetManager.INVALID_APPWIDGET_ID
    private var suppressListeners = false

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        binding = ActivityMainBinding.inflate(layoutInflater)
        setContentView(binding.root)

        val basePadPx = (16 * resources.displayMetrics.density).toInt()
        ViewCompat.setOnApplyWindowInsetsListener(binding.mainContent) { view, insets ->
            val bars = insets.getInsets(WindowInsetsCompat.Type.systemBars())
            view.setPadding(
                basePadPx + bars.left,
                basePadPx + bars.top,
                basePadPx + bars.right,
                basePadPx + bars.bottom
            )
            insets
        }
        ViewCompat.requestApplyInsets(binding.mainContent)

        prefs = PrefsStore(this)
        drawerStore = DrawerStore(this)
        repo = UsageRepository(this)

        appWidgetId = intent?.extras?.getInt(
            AppWidgetManager.EXTRA_APPWIDGET_ID,
            AppWidgetManager.INVALID_APPWIDGET_ID
        ) ?: AppWidgetManager.INVALID_APPWIDGET_ID

        if (appWidgetId != AppWidgetManager.INVALID_APPWIDGET_ID) {
            setResult(
                RESULT_OK,
                Intent().putExtra(AppWidgetManager.EXTRA_APPWIDGET_ID, appWidgetId)
            )
            binding.btnDoneWidgetConfig.visibility = View.VISIBLE
            binding.btnDoneWidgetConfig.setOnClickListener {
                FrequentAppsWidgetProvider.refreshAll(applicationContext, syncUsage = true)
                finish()
            }
        }

        adapter = RankedAppAdapter(packageManager) { rankedApp ->
            prefs.updateConfig { cfg ->
                cfg.copy(hiddenPackages = cfg.hiddenPackages + rankedApp.packageName)
            }
            applyConfigAndRefresh(syncUsage = false)
            Toast.makeText(
                this,
                getString(R.string.app_hidden_toast, rankedApp.label),
                Toast.LENGTH_SHORT
            ).show()
        }

        binding.rvPreview.layoutManager = LinearLayoutManager(this)
        binding.rvPreview.adapter = adapter
        binding.rvPreview.isNestedScrollingEnabled = false

        setupListeners()
        bindConfigToUi(prefs.loadConfig())
        bindDrawerConfigToUi(drawerStore.loadConfig())
    }

    override fun onResume() {
        super.onResume()
        updateUsageStatusCard()
        bindDrawerConfigToUi(drawerStore.loadConfig())
        refreshPreviewAndWidgets(syncUsage = true)
    }

    override fun onHiddenAppsUpdated() {
        bindConfigToUi(prefs.loadConfig())
        refreshPreviewAndWidgets(syncUsage = false)
    }

    private fun setupListeners() {
        binding.btnGrantUsage.setOnClickListener {
            val usageIntent = Intent(Settings.ACTION_USAGE_ACCESS_SETTINGS).apply {
                data = Uri.parse("package:$packageName")
            }
            runCatching { startActivity(usageIntent) }.onFailure {
                startActivity(Intent(Settings.ACTION_USAGE_ACCESS_SETTINGS))
            }
        }

        binding.btnAppInfo.setOnClickListener {
            startActivity(
                Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS).apply {
                    data = Uri.parse("package:$packageName")
                }
            )
        }

        binding.btnAddWidget.setOnClickListener {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                val manager = AppWidgetManager.getInstance(this)
                if (manager.isRequestPinAppWidgetSupported) {
                    val provider = ComponentName(this, FrequentAppsWidgetProvider::class.java)
                    manager.requestPinAppWidget(provider, null, null)
                } else {
                    Toast.makeText(this, R.string.add_widget_manual_hint, Toast.LENGTH_LONG).show()
                }
            } else {
                Toast.makeText(this, R.string.add_widget_manual_hint, Toast.LENGTH_LONG).show()
            }
        }

        binding.btnRefreshNow.setOnClickListener {
            refreshPreviewAndWidgets(syncUsage = true)
            Toast.makeText(this, R.string.refreshed_toast, Toast.LENGTH_SHORT).show()
        }

        binding.btnOpenAppDrawer.setOnClickListener {
            startActivity(
                Intent(this, AppDrawerActivity::class.java).apply {
                    putExtra(AppDrawerActivity.EXTRA_FORCE_BUILT_IN, true)
                }
            )
        }

        binding.btnPinAppDrawer.setOnClickListener {
            pinAppDrawerShortcut()
        }

        binding.toggleDrawerTarget.addOnButtonCheckedListener { _, checkedId, isChecked ->
            if (suppressListeners || !isChecked) return@addOnButtonCheckedListener
            val target = if (checkedId == R.id.btnDrawerTargetNative) {
                DrawerIconTarget.NATIVE_LAUNCHER
            } else {
                DrawerIconTarget.BUILT_IN
            }
            val updated = drawerStore.updateConfig { it.copy(iconTarget = target) }
            bindDrawerConfigToUi(updated)
        }

        binding.toggleTheme.addOnButtonCheckedListener { _, checkedId, isChecked ->
            if (suppressListeners || !isChecked) return@addOnButtonCheckedListener
            val mode = when (checkedId) {
                R.id.btnThemeLight -> ThemeMode.LIGHT
                R.id.btnThemeSystem -> ThemeMode.SYSTEM
                else -> ThemeMode.DARK
            }
            prefs.updateConfig { it.copy(themeMode = mode) }
            applyConfigAndRefresh(syncUsage = false)
        }

        binding.sliderOpacity.addOnChangeListener { _, value, fromUser ->
            val pct = value.toInt().coerceIn(0, 100)
            binding.tvOpacityValue.text = getString(R.string.opacity_percent_fmt, pct)
            if (fromUser && !suppressListeners) {
                prefs.updateConfig { it.copy(opacityPercent = pct) }
                applyConfigAndRefresh(syncUsage = false)
            }
        }

        binding.swShowHeader.setOnCheckedChangeListener { _, checked ->
            if (suppressListeners) return@setOnCheckedChangeListener
            prefs.updateConfig { it.copy(showHeader = checked) }
            applyConfigAndRefresh(syncUsage = false)
        }

        binding.swShowLabels.setOnCheckedChangeListener { _, checked ->
            if (suppressListeners) return@setOnCheckedChangeListener
            prefs.updateConfig { it.copy(showLabels = checked) }
            applyConfigAndRefresh(syncUsage = false)
        }

        binding.swReverseOrder.setOnCheckedChangeListener { _, checked ->
            if (suppressListeners) return@setOnCheckedChangeListener
            prefs.updateConfig { it.copy(reverseOrder = checked) }
            applyConfigAndRefresh(syncUsage = false)
        }

        binding.swShowLess.setOnCheckedChangeListener { _, checked ->
            if (suppressListeners) return@setOnCheckedChangeListener
            prefs.updateConfig { it.copy(showLess = checked) }
            applyConfigAndRefresh(syncUsage = false)
        }

        binding.chipGroupColumns.setOnCheckedStateChangeListener { _, checkedIds ->
            if (suppressListeners || checkedIds.isEmpty()) return@setOnCheckedStateChangeListener
            val cols = when (checkedIds.first()) {
                R.id.chipCols4 -> 4
                R.id.chipCols5 -> 5
                R.id.chipCols6 -> 6
                R.id.chipCols7 -> 7
                else -> 0
            }
            prefs.updateConfig { it.copy(columnsMode = cols) }
            applyConfigAndRefresh(syncUsage = false)
        }

        binding.chipGroupMaxApps.setOnCheckedStateChangeListener { _, checkedIds ->
            if (suppressListeners || checkedIds.isEmpty()) return@setOnCheckedStateChangeListener
            val max = if (checkedIds.first() == R.id.chipMax25) 25 else 50
            prefs.updateConfig { it.copy(maxApps = max) }
            applyConfigAndRefresh(syncUsage = false)
        }

        binding.swScrollable.setOnCheckedChangeListener { _, checked ->
            if (suppressListeners) return@setOnCheckedChangeListener
            prefs.updateConfig { it.copy(scrollable = checked) }
            applyConfigAndRefresh(syncUsage = false)
        }

        binding.swLauncherOnly.setOnCheckedChangeListener { _, checked ->
            if (suppressListeners) return@setOnCheckedChangeListener
            prefs.updateConfig { it.copy(launcherLaunchesOnly = checked) }
            resetAndRefreshPreview()
        }

        binding.btnManageHidden.setOnClickListener {
            HiddenAppsDialogFragment().show(supportFragmentManager, "hidden_apps")
        }
    }

    private fun pinAppDrawerShortcut() {
        val sm = getSystemService(ShortcutManager::class.java)
        if (sm != null && sm.isRequestPinShortcutSupported) {
            val launchIntent = Intent(this, AppDrawerActivity::class.java).apply {
                action = Intent.ACTION_VIEW
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TASK)
            }
            val shortcut = ShortcutInfo.Builder(this, "pin_app_drawer")
                .setShortLabel(getString(R.string.drawer_app_label))
                .setLongLabel(getString(R.string.drawer_app_label))
                .setIcon(Icon.createWithResource(this, R.mipmap.ic_drawer_launcher))
                .setIntent(launchIntent)
                .build()
            sm.requestPinShortcut(shortcut, null)
        } else {
            Toast.makeText(this, R.string.pin_drawer_manual_hint, Toast.LENGTH_LONG).show()
        }
    }

    private fun bindConfigToUi(config: WidgetConfig) {
        suppressListeners = true
        try {
            val themeBtnId = when (config.themeMode) {
                ThemeMode.DARK -> R.id.btnThemeDark
                ThemeMode.LIGHT -> R.id.btnThemeLight
                ThemeMode.SYSTEM -> R.id.btnThemeSystem
            }
            binding.toggleTheme.check(themeBtnId)
            binding.sliderOpacity.value = config.opacityPercent.toFloat()
            binding.tvOpacityValue.text =
                getString(R.string.opacity_percent_fmt, config.opacityPercent)

            binding.swShowHeader.isChecked = config.showHeader
            binding.swShowLabels.isChecked = config.showLabels
            binding.swReverseOrder.isChecked = config.reverseOrder
            binding.swShowLess.isChecked = config.showLess

            val colChipId = when (config.columnsMode) {
                4 -> R.id.chipCols4
                5 -> R.id.chipCols5
                6 -> R.id.chipCols6
                7 -> R.id.chipCols7
                else -> R.id.chipColsAuto
            }
            binding.chipGroupColumns.check(colChipId)

            binding.chipGroupMaxApps.check(
                if (config.maxApps <= 25) R.id.chipMax25 else R.id.chipMax50
            )
            binding.swScrollable.isChecked = config.scrollable
            binding.swLauncherOnly.isChecked = config.launcherLaunchesOnly

            binding.btnManageHidden.text =
                getString(R.string.manage_hidden_apps_fmt, config.hiddenPackages.size)
        } finally {
            suppressListeners = false
        }
    }

    private fun bindDrawerConfigToUi(config: DrawerConfig) {
        suppressListeners = true
        try {
            val isNative = config.iconTarget == DrawerIconTarget.NATIVE_LAUNCHER
            binding.toggleDrawerTarget.check(
                if (isNative) R.id.btnDrawerTargetNative else R.id.btnDrawerTargetBuiltIn
            )
            binding.tvDrawerTargetDesc.setText(
                if (isNative) R.string.drawer_target_desc_native else R.string.drawer_target_desc_built_in
            )
            binding.btnOpenAppDrawer.setText(
                if (isNative) R.string.btn_open_built_in_drawer else R.string.btn_open_app_drawer
            )
        } finally {
            suppressListeners = false
        }
    }

    private fun updateUsageStatusCard() {
        val granted = repo.hasUsageAccess()
        if (granted) {
            binding.tvUsageStatusTitle.setText(R.string.usage_status_granted_title)
            binding.tvUsageStatusDesc.setText(R.string.usage_status_granted_desc)
            binding.btnGrantUsage.visibility = View.GONE
            binding.btnAppInfo.visibility = View.GONE
            binding.cardUsageStatus.setCardBackgroundColor(
                ContextCompat.getColor(this, R.color.status_granted_bg)
            )
        } else {
            binding.tvUsageStatusTitle.setText(R.string.usage_status_needed_title)
            binding.tvUsageStatusDesc.setText(R.string.usage_status_needed_desc)
            binding.btnGrantUsage.visibility = View.VISIBLE
            binding.btnAppInfo.visibility = View.VISIBLE
            binding.cardUsageStatus.setCardBackgroundColor(
                ContextCompat.getColor(this, R.color.status_warning_bg)
            )
        }
    }

    private fun applyConfigAndRefresh(syncUsage: Boolean) {
        bindConfigToUi(prefs.loadConfig())
        refreshPreviewAndWidgets(syncUsage = syncUsage)
    }

    private fun resolvePreviewWidthDp(): Int {
        val targetId = if (appWidgetId != AppWidgetManager.INVALID_APPWIDGET_ID) {
            appWidgetId
        } else {
            AppWidgetManager.getInstance(this)
                .getAppWidgetIds(ComponentName(this, FrequentAppsWidgetProvider::class.java))
                .firstOrNull()
                ?: AppWidgetManager.INVALID_APPWIDGET_ID
        }
        return if (targetId != AppWidgetManager.INVALID_APPWIDGET_ID) {
            prefs.getWidgetWidthDp(targetId)
        } else {
            0
        }
    }

    private fun resetAndRefreshPreview() {
        lifecycleScope.launch {
            val config = prefs.loadConfig()
            val cols = WidgetLayoutCalculator.resolveColumns(
                widthDp = resolvePreviewWidthDp(),
                columnsMode = config.columnsMode
            )
            val collapsedCount = WidgetLayoutCalculator.collapsedCount(cols)

            val ranked = withContext(Dispatchers.IO) {
                val list = repo.resetAndResync(config = config, collapsedCount = collapsedCount)
                FrequentAppsWidgetProvider.refreshAll(applicationContext, syncUsage = false)
                list
            }

            binding.tvPreviewHeader.text = getString(R.string.preview_header_fmt, ranked.size)
            adapter.submitList(ranked)
        }
    }

    private fun refreshPreviewAndWidgets(syncUsage: Boolean) {
        lifecycleScope.launch {
            val config = prefs.loadConfig()
            val cols = WidgetLayoutCalculator.resolveColumns(
                widthDp = resolvePreviewWidthDp(),
                columnsMode = config.columnsMode
            )
            val collapsedCount = WidgetLayoutCalculator.collapsedCount(cols)

            val ranked = withContext(Dispatchers.IO) {
                val list = repo.syncAndRank(
                    config = config,
                    collapsedCount = collapsedCount,
                    syncEvents = syncUsage
                )
                FrequentAppsWidgetProvider.refreshAll(applicationContext, syncUsage = false)
                list
            }

            binding.tvPreviewHeader.text = getString(R.string.preview_header_fmt, ranked.size)
            adapter.submitList(ranked)
        }
    }
}
