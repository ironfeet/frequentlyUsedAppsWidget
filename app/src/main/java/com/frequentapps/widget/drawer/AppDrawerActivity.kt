package com.frequentapps.widget.drawer

import android.app.Activity
import android.content.BroadcastReceiver
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.content.pm.LauncherApps
import android.content.pm.ShortcutInfo
import android.graphics.Color
import android.graphics.drawable.ColorDrawable
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.os.Process
import android.provider.Settings
import android.speech.RecognizerIntent
import android.text.Editable
import android.text.TextWatcher
import android.view.Gravity
import android.view.KeyEvent
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.view.WindowManager
import android.view.inputmethod.EditorInfo
import android.view.inputmethod.InputMethodManager
import android.widget.CheckBox
import android.widget.EditText
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.PopupWindow
import android.widget.TextView
import android.widget.Toast
import androidx.activity.OnBackPressedCallback
import androidx.activity.result.contract.ActivityResultContracts
import androidx.appcompat.app.AlertDialog
import androidx.appcompat.app.AppCompatActivity
import androidx.core.view.ViewCompat
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import androidx.lifecycle.lifecycleScope
import androidx.recyclerview.widget.GridLayoutManager
import androidx.recyclerview.widget.LinearLayoutManager
import androidx.recyclerview.widget.RecyclerView
import com.frequentapps.widget.FrequentAppsApp
import com.frequentapps.widget.R
import com.frequentapps.widget.data.UsageRepository
import com.frequentapps.widget.databinding.ActivityAppDrawerBinding
import com.frequentapps.widget.ui.MainActivity
import com.frequentapps.widget.widget.FrequentAppsWidgetProvider
import com.google.android.material.button.MaterialButtonToggleGroup
import com.google.android.material.materialswitch.MaterialSwitch
import com.google.android.material.slider.Slider
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

class AppDrawerActivity : AppCompatActivity() {

    private lateinit var binding: ActivityAppDrawerBinding
    private lateinit var store: DrawerStore
    private lateinit var repo: AppDrawerRepository
    private lateinit var usageRepo: UsageRepository
    private lateinit var adapter: DrawerAdapter
    private lateinit var gridLayoutManager: GridLayoutManager

    private var allApps: List<DrawerApp> = emptyList()
    private var frequentApps: List<DrawerApp> = emptyList()
    private var folders: List<DrawerFolder> = emptyList()
    private var privateSpaceState: PrivateSpaceState = PrivateSpaceState.NotConfigured
    private var sectionPositions: Map<String, Int> = emptyMap()
    private var currentConfig: DrawerConfig = DrawerConfig()
    private var redirectedToNative: Boolean = false
    private var launchingApp: Boolean = false
    private var openKeyboardRunnable: Runnable? = null
    private var activePopup: PopupWindow? = null
    private val openDialogs = ArrayList<AlertDialog>()

    private val voiceLauncher = registerForActivityResult(
        ActivityResultContracts.StartActivityForResult()
    ) { result ->
        if (result.resultCode == Activity.RESULT_OK) {
            val spoken = result.data
                ?.getStringArrayListExtra(RecognizerIntent.EXTRA_RESULTS)
                ?.firstOrNull()
                ?.trim()
            if (!spoken.isNullOrEmpty()) {
                binding.etDrawerSearch.setText(spoken)
                binding.etDrawerSearch.setSelection(spoken.length)
            }
        }
    }

    private val systemReceiver = object : BroadcastReceiver() {
        override fun onReceive(context: Context, intent: Intent) {
            when (intent.action) {
                Intent.ACTION_PACKAGE_ADDED,
                Intent.ACTION_PACKAGE_REMOVED,
                Intent.ACTION_PACKAGE_CHANGED -> {
                    repo.evictPackage(intent.data?.schemeSpecificPart)
                    reloadDrawerData()
                }
                Intent.ACTION_PROFILE_AVAILABLE,
                Intent.ACTION_PROFILE_UNAVAILABLE -> {
                    reloadDrawerData()
                }
            }
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        if (maybeRedirectToNativeDrawer(intent)) {
            return
        }
        WindowCompat.setDecorFitsSystemWindows(window, false)
        binding = ActivityAppDrawerBinding.inflate(layoutInflater)
        setContentView(binding.root)

        store = DrawerStore(this)
        repo = AppDrawerRepository(this)
        usageRepo = UsageRepository(this)
        currentConfig = store.loadConfig()

        setupInsets()
        setupBackHandling()
        setupRecyclerAndIndexBar()
        setupSearchAndMenu()
        applyBackdropConfig(currentConfig)
        registerDynamicReceivers()
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        launchingApp = false
        if (maybeRedirectToNativeDrawer(intent)) {
            return
        }
        if (::binding.isInitialized) {
            if (!binding.etDrawerSearch.text.isNullOrEmpty()) {
                binding.etDrawerSearch.setText("")
            }
            binding.rvDrawerApps.scrollToPosition(0)
        }
    }

    override fun onResume() {
        super.onResume()
        if (redirectedToNative) return
        launchingApp = false
        currentConfig = store.loadConfig()
        applyBackdropConfig(currentConfig)
        reloadDrawerData()
        if (currentConfig.autoOpenKeyboard) {
            cancelPendingKeyboardOpen()
            val task = Runnable {
                if (!isFinishing && !isDestroyed) {
                    binding.etDrawerSearch.requestFocus()
                    val imm = getSystemService(InputMethodManager::class.java)
                    imm?.showSoftInput(binding.etDrawerSearch, InputMethodManager.SHOW_IMPLICIT)
                }
            }
            openKeyboardRunnable = task
            binding.etDrawerSearch.postDelayed(task, 120L)
        }
    }

    override fun onPause() {
        cancelPendingKeyboardOpen()
        super.onPause()
    }

    override fun onDestroy() {
        cancelPendingKeyboardOpen()
        activePopup?.dismiss()
        activePopup = null
        openDialogs.toList().forEach { runCatching { it.dismiss() } }
        openDialogs.clear()
        runCatching { unregisterReceiver(systemReceiver) }
        super.onDestroy()
    }

    private fun cancelPendingKeyboardOpen() {
        openKeyboardRunnable?.let {
            if (::binding.isInitialized) {
                binding.etDrawerSearch.removeCallbacks(it)
            }
        }
        openKeyboardRunnable = null
    }

    private fun hideSoftKeyboard() {
        cancelPendingKeyboardOpen()
        if (::binding.isInitialized) {
            val imm = getSystemService(InputMethodManager::class.java)
            imm?.hideSoftInputFromWindow(binding.etDrawerSearch.windowToken, 0)
        }
    }

    private fun trackDialog(dialog: AlertDialog): AlertDialog {
        openDialogs += dialog
        dialog.setOnDismissListener { openDialogs.remove(dialog) }
        return dialog
    }

    private fun setupBackHandling() {
        onBackPressedDispatcher.addCallback(
            this,
            object : OnBackPressedCallback(true) {
                override fun handleOnBackPressed() {
                    if (!binding.etDrawerSearch.text.isNullOrEmpty()) {
                        binding.etDrawerSearch.setText("")
                    } else {
                        hideSoftKeyboard()
                        finish()
                    }
                }
            }
        )
    }

    private fun setupInsets() {
        ViewCompat.setOnApplyWindowInsetsListener(binding.drawerRoot) { view, insets ->
            val bars = insets.getInsets(WindowInsetsCompat.Type.systemBars())
            view.setPadding(bars.left, bars.top, bars.right, bars.bottom)
            insets
        }
        ViewCompat.requestApplyInsets(binding.drawerRoot)
    }

    private fun setupRecyclerAndIndexBar() {
        adapter = DrawerAdapter(
            repo = repo,
            onAppClick = { launchDrawerApp(it) },
            onAppLongClick = { app, anchor -> showAppContextMenu(app, anchor) },
            onFolderClick = { showFolderOverlay(it) },
            onFolderLongClick = { folder, _ -> showFolderActionsDialog(folder) },
            onPrivateUnlockToggle = { lock ->
                val ok = PrivateSpaceHelper.toggleLock(this, lock)
                if (!ok) {
                    PrivateSpaceHelper.openPrivateSpaceSettings(this)
                } else {
                    binding.rvDrawerApps.postDelayed({ reloadDrawerData() }, 600L)
                }
            },
            onPrivateSettingsClick = { PrivateSpaceHelper.openPrivateSpaceSettings(this) },
            onPrivateDefaultHomeClick = { PrivateSpaceHelper.openDefaultHomeAppDrawer(this) }
        )

        gridLayoutManager = GridLayoutManager(this, currentConfig.columns)
        gridLayoutManager.spanSizeLookup = object : GridLayoutManager.SpanSizeLookup() {
            override fun getSpanSize(position: Int): Int {
                return when (adapter.getItemViewType(position)) {
                    DrawerAdapter.TYPE_DIVIDER,
                    DrawerAdapter.TYPE_PRIVATE_SPACE -> gridLayoutManager.spanCount
                    else -> 1
                }
            }
        }
        binding.rvDrawerApps.layoutManager = gridLayoutManager
        binding.rvDrawerApps.adapter = adapter
        binding.rvDrawerApps.setHasFixedSize(false)

        binding.alphabetIndexBar.onSectionSelected = { section, centerY ->
            val targetPos = AppDrawerOrganizer.findTargetPosition(section, sectionPositions)
            if (targetPos != null) {
                gridLayoutManager.scrollToPositionWithOffset(targetPos, 0)
            }
            showLetterBubble(section, centerY)
        }
        binding.alphabetIndexBar.onScrubEnd = {
            binding.tvLetterBubble.visibility = View.GONE
        }
    }

    private fun setupSearchAndMenu() {
        updateSearchTrailingIcon()
        binding.etDrawerSearch.addTextChangedListener(object : TextWatcher {
            override fun beforeTextChanged(s: CharSequence?, start: Int, count: Int, after: Int) = Unit
            override fun onTextChanged(s: CharSequence?, start: Int, before: Int, count: Int) = Unit
            override fun afterTextChanged(s: Editable?) {
                updateSearchTrailingIcon()
                renderOrganizedList()
            }
        })

        binding.etDrawerSearch.setOnEditorActionListener { _, actionId, event ->
            val isSearchAction = actionId == EditorInfo.IME_ACTION_SEARCH ||
                actionId == EditorInfo.IME_ACTION_GO ||
                (event?.keyCode == KeyEvent.KEYCODE_ENTER && event.action == KeyEvent.ACTION_DOWN)
            if (isSearchAction) {
                launchTopSearchResult()
                true
            } else {
                false
            }
        }

        binding.btnVoiceOrClear.setOnClickListener {
            if (!binding.etDrawerSearch.text.isNullOrEmpty()) {
                binding.etDrawerSearch.setText("")
            } else {
                val intent = Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH).apply {
                    putExtra(
                        RecognizerIntent.EXTRA_LANGUAGE_MODEL,
                        RecognizerIntent.LANGUAGE_MODEL_FREE_FORM
                    )
                }
                if (intent.resolveActivity(packageManager) != null) {
                    voiceLauncher.launch(intent)
                } else {
                    Toast.makeText(this, R.string.voice_search_unavailable, Toast.LENGTH_SHORT).show()
                }
            }
        }

        binding.btnDrawerMenu.setOnClickListener { showDrawerOverflowPopup(it) }
    }

    private fun updateSearchTrailingIcon() {
        val hasQuery = !binding.etDrawerSearch.text.isNullOrEmpty()
        binding.btnVoiceOrClear.setImageResource(
            if (hasQuery) R.drawable.ic_close else R.drawable.ic_mic
        )
    }

    private fun applyBackdropConfig(config: DrawerConfig) {
        val alpha = ((config.scrimOpacityPercent.coerceIn(0, 100) * 255) / 100)
        binding.drawerRoot.setBackgroundColor(Color.argb(alpha, 25, 26, 24))

        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            if (config.blurEnabled) {
                window.addFlags(WindowManager.LayoutParams.FLAG_BLUR_BEHIND)
                window.setBackgroundBlurRadius(56)
            } else {
                window.clearFlags(WindowManager.LayoutParams.FLAG_BLUR_BEHIND)
                window.setBackgroundBlurRadius(0)
            }
        }
    }

    private fun reloadDrawerData() {
        lifecycleScope.launch {
            val (loadedAll, loadedFreq, loadedFolders, loadedPrivate) = withContext(Dispatchers.IO) {
                val (apps, freq) = repo.loadAllApps()
                val flds = store.loadFolders()
                val ps = PrivateSpaceHelper.loadState(this@AppDrawerActivity)
                Quad(apps, freq, flds, ps)
            }
            allApps = loadedAll
            frequentApps = loadedFreq
            folders = loadedFolders
            privateSpaceState = loadedPrivate
            renderOrganizedList()
        }
    }

    private fun renderOrganizedList() {
        currentConfig = store.loadConfig()
        if (gridLayoutManager.spanCount != currentConfig.columns) {
            gridLayoutManager.spanCount = currentConfig.columns
        }
        val query = binding.etDrawerSearch.text?.toString().orEmpty()
        val organized = AppDrawerOrganizer.organize(
            allApps = allApps,
            frequentApps = frequentApps,
            folders = folders,
            config = currentConfig,
            query = query,
            privateSpaceState = privateSpaceState
        )
        sectionPositions = organized.sectionPositions
        adapter.submit(organized.entries, currentConfig.iconSize.dp, currentConfig.columns)

        val showIndexBar = query.isBlank() && currentConfig.sortOrder == DrawerSortOrder.ALPHABETICAL
        binding.alphabetIndexBar.setShowRecent(currentConfig.showRecentRow)
        binding.alphabetIndexBar.visibility = if (showIndexBar) View.VISIBLE else View.GONE
        binding.tvDrawerEmpty.visibility =
            if (organized.entries.isEmpty()) View.VISIBLE else View.GONE
    }

    private fun showLetterBubble(section: String, touchCenterY: Float) {
        val bubble = binding.tvLetterBubble
        bubble.text = section
        bubble.visibility = View.VISIBLE
        val parentH = binding.drawerBody.height
        val bh = bubble.height.takeIf { it > 0 } ?: (56 * resources.displayMetrics.density).toInt()
        val maxY = (parentH - bh).coerceAtLeast(0).toFloat()
        bubble.translationY = (touchCenterY - bh / 2f).coerceIn(0f, maxY)
    }

    private fun launchTopSearchResult() {
        for (entry in adapter.items) {
            if (entry is DrawerEntry.AppItem) {
                launchDrawerApp(entry.app)
                return
            } else if (entry is DrawerEntry.FolderItem) {
                showFolderOverlay(entry)
                return
            }
        }
    }

    private fun launchDrawerApp(app: DrawerApp) {
        if (launchingApp) return
        launchingApp = true
        hideSoftKeyboard()
        if (app.isPrivateSpace) {
            PrivateSpaceHelper.launchPrivateApp(this, app.packageName, app.activityName)
            finish()
            return
        }

        val launchIntent = Intent(Intent.ACTION_MAIN).apply {
            addCategory(Intent.CATEGORY_LAUNCHER)
            component = ComponentName(app.packageName, app.activityName)
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_RESET_TASK_IF_NEEDED)
        }
        val launched = runCatching {
            startActivity(launchIntent)
            true
        }.getOrElse {
            packageManager.getLaunchIntentForPackage(app.packageName)?.let { fallback ->
                fallback.addFlags(
                    Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_RESET_TASK_IF_NEEDED
                )
                runCatching { startActivity(fallback); true }.getOrDefault(false)
            } ?: false
        }

        if (launched) {
            val appCtx = applicationContext
            FrequentAppsApp.appScope.launch {
                usageRepo.recordDirectLaunch(app.packageName)
                FrequentAppsWidgetProvider.refreshAll(appCtx, syncUsage = false)
            }
            finish()
        } else {
            launchingApp = false
            Toast.makeText(this, R.string.launch_failed_toast, Toast.LENGTH_SHORT).show()
        }
    }

    private fun showDrawerOverflowPopup(anchor: View) {
        val popupView = LayoutInflater.from(this).inflate(R.layout.dialog_drawer_menu, null)
        val popup = PopupWindow(
            popupView,
            (248 * resources.displayMetrics.density).toInt(),
            ViewGroup.LayoutParams.WRAP_CONTENT,
            true
        ).apply {
            setBackgroundDrawable(ColorDrawable(Color.TRANSPARENT))
            elevation = 16f
        }

        val swRecent = popupView.findViewById<MaterialSwitch>(R.id.swDrawerRecent)
        swRecent.isChecked = currentConfig.showRecentRow
        swRecent.setOnCheckedChangeListener { _, checked ->
            store.updateConfig { it.copy(showRecentRow = checked) }
            renderOrganizedList()
        }
        popupView.findViewById<View>(R.id.rowMenuShowRecent).setOnClickListener {
            swRecent.isChecked = !swRecent.isChecked
        }

        popupView.findViewById<View>(R.id.rowMenuCreateFolder).setOnClickListener {
            popup.dismiss()
            showCreateFolderDialog()
        }

        popupView.findViewById<View>(R.id.rowMenuDisplayLayout).setOnClickListener {
            popup.dismiss()
            showDisplayLayoutDialog()
        }

        popupView.findViewById<View>(R.id.rowMenuHiddenApps).setOnClickListener {
            popup.dismiss()
            startActivity(Intent(this, HiddenAppsActivity::class.java))
        }

        popupView.findViewById<View>(R.id.rowMenuWidgetSettings).setOnClickListener {
            popup.dismiss()
            startActivity(
                Intent(this, MainActivity::class.java).apply {
                    addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                }
            )
        }

        activePopup?.dismiss()
        activePopup = popup
        popup.setOnDismissListener {
            if (activePopup === popup) activePopup = null
        }
        popup.showAsDropDown(anchor, 0, 8, Gravity.END)
    }

    private fun showDisplayLayoutDialog() {
        val view = LayoutInflater.from(this).inflate(R.layout.dialog_drawer_layout, null)
        val toggleCols = view.findViewById<MaterialButtonToggleGroup>(R.id.toggleDrawerCols)
        val toggleIcon = view.findViewById<MaterialButtonToggleGroup>(R.id.toggleDrawerIconSize)
        val toggleSort = view.findViewById<MaterialButtonToggleGroup>(R.id.toggleDrawerSort)
        val sliderOpacity = view.findViewById<Slider>(R.id.sliderDrawerOpacity)
        val tvOpacity = view.findViewById<TextView>(R.id.tvDrawerOpacityVal)
        val swBlur = view.findViewById<MaterialSwitch>(R.id.swDrawerBlur)
        val swKeyboard = view.findViewById<MaterialSwitch>(R.id.swDrawerAutoKeyboard)
        val swPrivate = view.findViewById<MaterialSwitch>(R.id.swDrawerShowPrivate)
        val swUseNative = view.findViewById<MaterialSwitch>(R.id.swDrawerUseNative)

        val cfg = store.loadConfig()
        toggleCols.check(
            when (cfg.columns) {
                4 -> R.id.btnDrawerCol4
                6 -> R.id.btnDrawerCol6
                else -> R.id.btnDrawerCol5
            }
        )
        toggleIcon.check(
            when (cfg.iconSize) {
                DrawerIconSize.SMALL -> R.id.btnDrawerIconSmall
                DrawerIconSize.LARGE -> R.id.btnDrawerIconLarge
                else -> R.id.btnDrawerIconMed
            }
        )
        toggleSort.check(
            when (cfg.sortOrder) {
                DrawerSortOrder.MOST_USED -> R.id.btnSortMostUsed
                DrawerSortOrder.INSTALL_DATE -> R.id.btnSortInstallDate
                else -> R.id.btnSortAlpha
            }
        )
        sliderOpacity.value = cfg.scrimOpacityPercent.toFloat()
        tvOpacity.text = getString(R.string.opacity_percent_fmt, cfg.scrimOpacityPercent)
        swBlur.isChecked = cfg.blurEnabled
        swKeyboard.isChecked = cfg.autoOpenKeyboard
        swPrivate.isChecked = cfg.showPrivateSpaceCard
        swUseNative.isChecked = cfg.iconTarget == DrawerIconTarget.NATIVE_LAUNCHER

        toggleCols.addOnButtonCheckedListener { _, id, checked ->
            if (!checked) return@addOnButtonCheckedListener
            val cols = when (id) {
                R.id.btnDrawerCol4 -> 4
                R.id.btnDrawerCol6 -> 6
                else -> 5
            }
            store.updateConfig { it.copy(columns = cols) }
            renderOrganizedList()
        }

        toggleIcon.addOnButtonCheckedListener { _, id, checked ->
            if (!checked) return@addOnButtonCheckedListener
            val sz = when (id) {
                R.id.btnDrawerIconSmall -> DrawerIconSize.SMALL
                R.id.btnDrawerIconLarge -> DrawerIconSize.LARGE
                else -> DrawerIconSize.MEDIUM
            }
            store.updateConfig { it.copy(iconSize = sz) }
            renderOrganizedList()
        }

        toggleSort.addOnButtonCheckedListener { _, id, checked ->
            if (!checked) return@addOnButtonCheckedListener
            val sort = when (id) {
                R.id.btnSortMostUsed -> DrawerSortOrder.MOST_USED
                R.id.btnSortInstallDate -> DrawerSortOrder.INSTALL_DATE
                else -> DrawerSortOrder.ALPHABETICAL
            }
            store.updateConfig { it.copy(sortOrder = sort) }
            renderOrganizedList()
        }

        sliderOpacity.addOnChangeListener { _, value, fromUser ->
            val pct = value.toInt().coerceIn(0, 100)
            tvOpacity.text = getString(R.string.opacity_percent_fmt, pct)
            if (fromUser) {
                val updated = store.updateConfig { it.copy(scrimOpacityPercent = pct) }
                applyBackdropConfig(updated)
            }
        }

        swBlur.setOnCheckedChangeListener { _, checked ->
            val updated = store.updateConfig { it.copy(blurEnabled = checked) }
            applyBackdropConfig(updated)
        }
        swKeyboard.setOnCheckedChangeListener { _, checked ->
            store.updateConfig { it.copy(autoOpenKeyboard = checked) }
        }
        swPrivate.setOnCheckedChangeListener { _, checked ->
            store.updateConfig { it.copy(showPrivateSpaceCard = checked) }
            renderOrganizedList()
        }
        swUseNative.setOnCheckedChangeListener { _, checked ->
            val target = if (checked) {
                DrawerIconTarget.NATIVE_LAUNCHER
            } else {
                DrawerIconTarget.BUILT_IN
            }
            store.updateConfig { it.copy(iconTarget = target) }
        }

        trackDialog(
            AlertDialog.Builder(this)
                .setTitle(R.string.menu_display_layout)
                .setView(view)
                .setPositiveButton(android.R.string.ok, null)
                .create()
        ).show()
    }

    private fun showCreateFolderDialog(initialApp: DrawerApp? = null) {
        val input = EditText(this).apply {
            hint = getString(R.string.folder_name_hint)
            setSingleLine(true)
            setPadding(48, 32, 48, 24)
        }
        trackDialog(
            AlertDialog.Builder(this)
                .setTitle(R.string.create_folder_title)
                .setView(input)
                .setNegativeButton(android.R.string.cancel, null)
                .setPositiveButton(R.string.next_pick_apps) { _, _ ->
                    val name = input.text?.toString()?.trim().orEmpty().ifEmpty { "Folder" }
                    val preselected = initialApp?.let { listOf(it.key) } ?: emptyList()
                    val created = store.createFolder(name, preselected)
                    folders = store.loadFolders()
                    renderOrganizedList()
                    if (initialApp == null) {
                        showFolderAppsPicker(created)
                    }
                }
                .create()
        ).show()
    }

    private fun showFolderOverlay(folderItem: DrawerEntry.FolderItem) {
        val view = LayoutInflater.from(this).inflate(R.layout.dialog_folder_overlay, null)
        val tvTitle = view.findViewById<TextView>(R.id.tvFolderOverlayTitle)
        val rvApps = view.findViewById<RecyclerView>(R.id.rvFolderApps)
        val btnAddApps = view.findViewById<View>(R.id.btnFolderAddApps)
        val btnDelete = view.findViewById<View>(R.id.btnFolderDelete)

        var currentFolder = folderItem.folder
        tvTitle.text = currentFolder.name

        var dialogRef: AlertDialog? = null
        val memberAdapter = DrawerAdapter(
            repo = repo,
            onAppClick = { app ->
                dialogRef?.dismiss()
                launchDrawerApp(app)
            },
            onAppLongClick = { app, _ ->
                trackDialog(
                    AlertDialog.Builder(this)
                        .setTitle(app.label)
                        .setItems(arrayOf(getString(R.string.remove_from_folder))) { _, _ ->
                            store.removeAppFromFolder(currentFolder.id, app.key)
                            folders = store.loadFolders()
                            renderOrganizedList()
                            dialogRef?.dismiss()
                        }
                        .create()
                ).show()
            },
            onFolderClick = {},
            onFolderLongClick = { _, _ -> },
            onPrivateUnlockToggle = {},
            onPrivateSettingsClick = {},
            onPrivateDefaultHomeClick = {}
        )
        rvApps.layoutManager = GridLayoutManager(this, 4)
        rvApps.adapter = memberAdapter
        memberAdapter.submit(
            folderItem.apps.map { DrawerEntry.AppItem(it) },
            currentConfig.iconSize.dp,
            4
        )

        tvTitle.setOnClickListener {
            showRenameFolderDialog(currentFolder) { newName ->
                currentFolder = currentFolder.copy(name = newName)
                tvTitle.text = newName
            }
        }
        btnAddApps.setOnClickListener {
            dialogRef?.dismiss()
            showFolderAppsPicker(currentFolder)
        }
        btnDelete.setOnClickListener {
            store.deleteFolder(currentFolder.id)
            folders = store.loadFolders()
            renderOrganizedList()
            dialogRef?.dismiss()
        }

        dialogRef = trackDialog(
            AlertDialog.Builder(this)
                .setView(view)
                .create()
        ).apply {
            window?.setBackgroundDrawable(ColorDrawable(Color.TRANSPARENT))
            show()
        }
    }

    private fun showFolderActionsDialog(folderItem: DrawerEntry.FolderItem) {
        val opts = arrayOf(
            getString(R.string.rename_folder),
            getString(R.string.edit_folder_apps),
            getString(R.string.delete_folder)
        )
        trackDialog(
            AlertDialog.Builder(this)
                .setTitle(folderItem.folder.name)
                .setItems(opts) { _, which ->
                    when (which) {
                        0 -> showRenameFolderDialog(folderItem.folder) {}
                        1 -> showFolderAppsPicker(folderItem.folder)
                        2 -> {
                            store.deleteFolder(folderItem.folder.id)
                            folders = store.loadFolders()
                            renderOrganizedList()
                        }
                    }
                }
                .create()
        ).show()
    }

    private fun showRenameFolderDialog(folder: DrawerFolder, onRenamed: (String) -> Unit) {
        val input = EditText(this).apply {
            setText(folder.name)
            setSelection(folder.name.length)
            setSingleLine(true)
            setPadding(48, 32, 48, 24)
        }
        trackDialog(
            AlertDialog.Builder(this)
                .setTitle(R.string.rename_folder)
                .setView(input)
                .setNegativeButton(android.R.string.cancel, null)
                .setPositiveButton(R.string.save) { _, _ ->
                    val newName = input.text?.toString()?.trim().orEmpty()
                    if (newName.isNotEmpty()) {
                        store.renameFolder(folder.id, newName)
                        folders = store.loadFolders()
                        renderOrganizedList()
                        onRenamed(newName)
                    }
                }
                .create()
        ).show()
    }

    private fun showFolderAppsPicker(folder: DrawerFolder) {
        val dialogView = LayoutInflater.from(this).inflate(R.layout.dialog_hidden_apps, null)
        val etSearch = dialogView.findViewById<EditText>(R.id.etSearchApps)
        val rv = dialogView.findViewById<RecyclerView>(R.id.rvHiddenApps)

        val selected = folder.appKeys.toMutableSet()
        val sortedApps = allApps
            .filterNot { AppDrawerOrganizer.isHidden(it, currentConfig.hiddenAppKeys) }
            .sortedBy { it.label.lowercase() }

        val pickAdapter = MultiPickAppsAdapter(repo, sortedApps, selected)
        rv.layoutManager = LinearLayoutManager(this)
        rv.adapter = pickAdapter

        etSearch.addTextChangedListener(object : TextWatcher {
            override fun beforeTextChanged(s: CharSequence?, start: Int, count: Int, after: Int) = Unit
            override fun onTextChanged(s: CharSequence?, start: Int, before: Int, count: Int) = Unit
            override fun afterTextChanged(s: Editable?) {
                val q = s?.toString()?.trim()?.lowercase().orEmpty()
                pickAdapter.filter(q)
            }
        })

        trackDialog(
            AlertDialog.Builder(this)
                .setTitle(getString(R.string.edit_folder_apps_fmt, folder.name))
                .setView(dialogView)
                .setNegativeButton(android.R.string.cancel, null)
                .setPositiveButton(R.string.save) { _, _ ->
                    store.setFolderApps(folder.id, selected.toList())
                    folders = store.loadFolders()
                    renderOrganizedList()
                }
                .create()
        ).show()
    }

    private fun showAppContextMenu(app: DrawerApp, @Suppress("UNUSED_PARAMETER") anchor: View) {
        if (app.isPrivateSpace) return

        val shortcuts = queryAppShortcuts(app.packageName)
        val labels = ArrayList<String>()
        val actions = ArrayList<() -> Unit>()

        for (sc in shortcuts) {
            val title = (sc.shortLabel ?: sc.longLabel)?.toString()?.trim().orEmpty()
            if (title.isEmpty()) continue
            labels += title
            actions += {
                val launcherApps = getSystemService(LauncherApps::class.java)
                runCatching {
                    launcherApps?.startShortcut(sc, null, null)
                    finish()
                }
            }
        }

        labels += getString(R.string.menu_add_to_folder)
        actions += { showAddAppToFolderDialog(app) }

        labels += getString(R.string.menu_hide_app)
        actions += {
            store.hideApp(app.key)
            renderOrganizedList()
            val appCtx = applicationContext
            FrequentAppsApp.appScope.launch {
                FrequentAppsWidgetProvider.refreshAll(appCtx, syncUsage = false)
            }
            Toast.makeText(this, getString(R.string.app_hidden_toast, app.label), Toast.LENGTH_SHORT).show()
        }

        labels += getString(R.string.menu_app_info)
        actions += {
            startActivity(
                Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS).apply {
                    data = Uri.parse("package:${app.packageName}")
                }
            )
        }

        labels += getString(R.string.menu_uninstall)
        actions += {
            startActivity(
                Intent(Intent.ACTION_DELETE).apply {
                    data = Uri.parse("package:${app.packageName}")
                }
            )
        }

        trackDialog(
            AlertDialog.Builder(this)
                .setTitle(app.label)
                .setIcon(repo.getIcon(app))
                .setItems(labels.toTypedArray()) { _, which ->
                    actions[which].invoke()
                }
                .create()
        ).show()
    }

    private fun queryAppShortcuts(packageName: String): List<ShortcutInfo> {
        val launcherApps = getSystemService(LauncherApps::class.java) ?: return emptyList()
        return runCatching {
            val query = LauncherApps.ShortcutQuery().apply {
                setPackage(packageName)
                setQueryFlags(
                    LauncherApps.ShortcutQuery.FLAG_MATCH_DYNAMIC or
                        LauncherApps.ShortcutQuery.FLAG_MATCH_MANIFEST or
                        LauncherApps.ShortcutQuery.FLAG_MATCH_PINNED
                )
            }
            launcherApps.getShortcuts(query, Process.myUserHandle())?.take(3) ?: emptyList()
        }.getOrDefault(emptyList())
    }

    private fun showAddAppToFolderDialog(app: DrawerApp) {
        val currentFolders = store.loadFolders()
        val titles = currentFolders.map { it.name } + getString(R.string.new_folder_option)
        trackDialog(
            AlertDialog.Builder(this)
                .setTitle(getString(R.string.choose_folder_for_fmt, app.label))
                .setItems(titles.toTypedArray()) { _, which ->
                    if (which == currentFolders.size) {
                        showCreateFolderDialog(initialApp = app)
                    } else {
                        store.addAppToFolder(currentFolders[which].id, app.key)
                        folders = store.loadFolders()
                        renderOrganizedList()
                    }
                }
                .create()
        ).show()
    }

    private fun registerDynamicReceivers() {
        val pkgFilter = IntentFilter().apply {
            addAction(Intent.ACTION_PACKAGE_ADDED)
            addAction(Intent.ACTION_PACKAGE_REMOVED)
            addAction(Intent.ACTION_PACKAGE_CHANGED)
            addDataScheme("package")
        }
        val profileFilter = IntentFilter().apply {
            addAction(Intent.ACTION_PROFILE_AVAILABLE)
            addAction(Intent.ACTION_PROFILE_UNAVAILABLE)
        }
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            registerReceiver(systemReceiver, pkgFilter, RECEIVER_NOT_EXPORTED)
            registerReceiver(systemReceiver, profileFilter, RECEIVER_NOT_EXPORTED)
        } else {
            @Suppress("UnspecifiedRegisterReceiverFlag")
            registerReceiver(systemReceiver, pkgFilter)
            @Suppress("UnspecifiedRegisterReceiverFlag")
            registerReceiver(systemReceiver, profileFilter)
        }
    }

    private fun maybeRedirectToNativeDrawer(launchIntent: Intent?): Boolean {
        if (launchIntent?.getBooleanExtra(EXTRA_FORCE_BUILT_IN, false) == true) {
            redirectedToNative = false
            return false
        }
        val iconTarget = DrawerStore(this).loadConfig().iconTarget
        if (iconTarget != DrawerIconTarget.NATIVE_LAUNCHER) {
            redirectedToNative = false
            return false
        }
        if (NativeAppDrawerLauncher.open(this)) {
            redirectedToNative = true
            finish()
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE) {
                overrideActivityTransition(OVERRIDE_TRANSITION_CLOSE, 0, 0)
            } else {
                @Suppress("DEPRECATION")
                overridePendingTransition(0, 0)
            }
            return true
        }
        redirectedToNative = false
        Toast.makeText(this, R.string.native_drawer_unavailable_toast, Toast.LENGTH_SHORT).show()
        return false
    }

    private data class Quad<A, B, C, D>(val a: A, val b: B, val c: C, val d: D)

    private class MultiPickAppsAdapter(
        private val repo: AppDrawerRepository,
        private val allApps: List<DrawerApp>,
        private val selectedKeys: MutableSet<String>
    ) : RecyclerView.Adapter<MultiPickAppsAdapter.VH>() {

        private var filtered: List<DrawerApp> = allApps

        fun filter(q: String) {
            filtered = if (q.isEmpty()) {
                allApps
            } else {
                allApps.filter {
                    it.label.lowercase().contains(q) || it.packageName.lowercase().contains(q)
                }
            }
            notifyDataSetChanged()
        }

        override fun onCreateViewHolder(parent: ViewGroup, viewType: Int): VH {
            val view = LayoutInflater.from(parent.context)
                .inflate(R.layout.item_hidden_app, parent, false)
            return VH(view)
        }

        override fun getItemCount(): Int = filtered.size

        override fun onBindViewHolder(holder: VH, position: Int) {
            val app = filtered[position]
            holder.ivIcon.setImageDrawable(repo.getIcon(app))
            holder.tvLabel.text = app.label
            holder.tvPkg.text = app.packageName
            holder.cb.setOnCheckedChangeListener(null)
            holder.cb.isChecked = app.key in selectedKeys
            holder.cb.setOnCheckedChangeListener { _, checked ->
                if (checked) selectedKeys.add(app.key) else selectedKeys.remove(app.key)
            }
            holder.itemView.setOnClickListener {
                holder.cb.isChecked = !holder.cb.isChecked
            }
        }

        class VH(itemView: View) : RecyclerView.ViewHolder(itemView) {
            val ivIcon: ImageView = itemView.findViewById(R.id.ivAppIcon)
            val tvLabel: TextView = itemView.findViewById(R.id.tvAppLabel)
            val tvPkg: TextView = itemView.findViewById(R.id.tvAppPackage)
            val cb: CheckBox = itemView.findViewById(R.id.cbHidden)
        }
    }

    companion object {
        const val EXTRA_FORCE_BUILT_IN = "com.frequentapps.widget.extra.FORCE_BUILT_IN"
    }
}
