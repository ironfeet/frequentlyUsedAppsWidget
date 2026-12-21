package com.frequentapps.widget.drawer

import android.content.ComponentName
import android.content.Intent
import android.os.Bundle
import android.text.Editable
import android.text.TextWatcher
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.widget.Button
import android.widget.CheckBox
import android.widget.EditText
import android.widget.ImageView
import android.widget.TextView
import android.widget.Toast
import androidx.appcompat.app.AlertDialog
import androidx.appcompat.app.AppCompatActivity
import androidx.biometric.BiometricManager
import androidx.biometric.BiometricPrompt
import androidx.core.content.ContextCompat
import androidx.core.view.ViewCompat
import androidx.core.view.WindowInsetsCompat
import androidx.lifecycle.lifecycleScope
import androidx.recyclerview.widget.LinearLayoutManager
import androidx.recyclerview.widget.RecyclerView
import com.frequentapps.widget.FrequentAppsApp
import com.frequentapps.widget.R
import com.frequentapps.widget.databinding.ActivityHiddenAppsBinding
import com.frequentapps.widget.widget.FrequentAppsWidgetProvider
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/**
 * Hidden apps manager for the App Drawer, with optional biometric/device-PIN protection.
 */
class HiddenAppsActivity : AppCompatActivity() {

    private lateinit var binding: ActivityHiddenAppsBinding
    private lateinit var store: DrawerStore
    private lateinit var repo: AppDrawerRepository
    private lateinit var adapter: HiddenListAdapter

    private var allApps: List<DrawerApp> = emptyList()
    private var unlocked = false
    private var awaitingAuth = false
    private var userCancelledAuth = false
    private var activeDialog: AlertDialog? = null

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        binding = ActivityHiddenAppsBinding.inflate(layoutInflater)
        setContentView(binding.root)

        val basePad = (16 * resources.displayMetrics.density).toInt()
        ViewCompat.setOnApplyWindowInsetsListener(binding.hiddenAppsRoot) { v, insets ->
            val bars = insets.getInsets(WindowInsetsCompat.Type.systemBars())
            v.setPadding(
                basePad + bars.left,
                basePad + bars.top,
                basePad + bars.right,
                basePad + bars.bottom
            )
            insets
        }
        ViewCompat.requestApplyInsets(binding.hiddenAppsRoot)

        store = DrawerStore(this)
        repo = AppDrawerRepository(this)

        adapter = HiddenListAdapter(
            repo = repo,
            onLaunch = { app ->
                val intent = Intent(Intent.ACTION_MAIN).apply {
                    addCategory(Intent.CATEGORY_LAUNCHER)
                    component = ComponentName(app.packageName, app.activityName)
                    addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_RESET_TASK_IF_NEEDED)
                }
                val launched = runCatching {
                    startActivity(intent)
                    true
                }.getOrElse {
                    packageManager.getLaunchIntentForPackage(app.packageName)?.let { fallback ->
                        fallback.addFlags(
                            Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_RESET_TASK_IF_NEEDED
                        )
                        runCatching { startActivity(fallback); true }.getOrDefault(false)
                    } ?: false
                }
                if (!launched) {
                    Toast.makeText(this, R.string.launch_failed_toast, Toast.LENGTH_SHORT).show()
                }
            },
            onUnhide = { app ->
                store.unhideApp(app.key)
                store.unhideApp(app.packageName)
                refreshHiddenList()
                val appCtx = applicationContext
                FrequentAppsApp.appScope.launch {
                    FrequentAppsWidgetProvider.refreshAll(appCtx, syncUsage = false)
                }
            }
        )
        binding.rvHiddenList.layoutManager = LinearLayoutManager(this)
        binding.rvHiddenList.adapter = adapter

        val cfg = store.loadConfig()
        binding.swLockHidden.isChecked = cfg.lockHiddenApps
        binding.swLockHidden.setOnCheckedChangeListener { _, checked ->
            if (checked && !canAuthenticate()) {
                binding.swLockHidden.isChecked = false
                Toast.makeText(this, R.string.hidden_apps_no_credential_toast, Toast.LENGTH_LONG).show()
                return@setOnCheckedChangeListener
            }
            store.updateConfig { it.copy(lockHiddenApps = checked) }
        }

        binding.btnAddHiddenApps.isEnabled = false
        binding.btnAddHiddenApps.setOnClickListener { showAddHiddenPicker() }
        binding.btnUnlockHidden.setOnClickListener {
            userCancelledAuth = false
            authenticateAndReveal()
        }
        binding.btnBackHidden.setOnClickListener { finish() }

        if (cfg.lockHiddenApps && canAuthenticate()) {
            binding.hiddenContentGroup.visibility = View.GONE
            binding.hiddenLockedGate.visibility = View.VISIBLE
            authenticateAndReveal()
        } else {
            revealContent()
        }
    }

    override fun onResume() {
        super.onResume()
        if (!unlocked && !awaitingAuth && !userCancelledAuth &&
            store.loadConfig().lockHiddenApps && canAuthenticate()
        ) {
            authenticateAndReveal()
        }
    }

    override fun onStop() {
        super.onStop()
        if (!isChangingConfigurations && !awaitingAuth &&
            store.loadConfig().lockHiddenApps && canAuthenticate()
        ) {
            unlocked = false
            userCancelledAuth = false
            binding.hiddenContentGroup.visibility = View.GONE
            binding.hiddenLockedGate.visibility = View.VISIBLE
        }
    }

    override fun onDestroy() {
        activeDialog?.dismiss()
        activeDialog = null
        super.onDestroy()
    }

    private fun canAuthenticate(): Boolean {
        val mgr = BiometricManager.from(this)
        val res = mgr.canAuthenticate(
            BiometricManager.Authenticators.BIOMETRIC_STRONG or
                BiometricManager.Authenticators.DEVICE_CREDENTIAL
        )
        return res == BiometricManager.BIOMETRIC_SUCCESS
    }

    private fun authenticateAndReveal() {
        if (awaitingAuth) return
        awaitingAuth = true
        val executor = ContextCompat.getMainExecutor(this)
        val prompt = BiometricPrompt(
            this,
            executor,
            object : BiometricPrompt.AuthenticationCallback() {
                override fun onAuthenticationSucceeded(result: BiometricPrompt.AuthenticationResult) {
                    awaitingAuth = false
                    userCancelledAuth = false
                    revealContent()
                }

                override fun onAuthenticationError(errorCode: Int, errString: CharSequence) {
                    awaitingAuth = false
                    userCancelledAuth = true
                    Toast.makeText(this@HiddenAppsActivity, errString, Toast.LENGTH_SHORT).show()
                }
            }
        )
        val info = BiometricPrompt.PromptInfo.Builder()
            .setTitle(getString(R.string.hidden_apps_lock_title))
            .setSubtitle(getString(R.string.hidden_apps_lock_subtitle))
            .setAllowedAuthenticators(
                BiometricManager.Authenticators.BIOMETRIC_STRONG or
                    BiometricManager.Authenticators.DEVICE_CREDENTIAL
            )
            .build()
        prompt.authenticate(info)
    }

    private fun revealContent() {
        unlocked = true
        binding.hiddenLockedGate.visibility = View.GONE
        binding.hiddenContentGroup.visibility = View.VISIBLE
        loadAppsAndRender()
    }

    private fun loadAppsAndRender() {
        binding.btnAddHiddenApps.isEnabled = false
        lifecycleScope.launch {
            allApps = withContext(Dispatchers.IO) {
                repo.loadAllApps().first.sortedBy { it.label.lowercase() }
            }
            binding.btnAddHiddenApps.isEnabled = true
            refreshHiddenList()
        }
    }

    private fun refreshHiddenList() {
        if (!unlocked) return
        val hiddenKeys = store.loadConfig().hiddenAppKeys
        val hidden = allApps.filter { AppDrawerOrganizer.isHidden(it, hiddenKeys) }
        adapter.submit(hidden)
        binding.tvHiddenEmpty.visibility = if (hidden.isEmpty()) View.VISIBLE else View.GONE
    }

    private fun showAddHiddenPicker() {
        val dialogView = LayoutInflater.from(this).inflate(R.layout.dialog_hidden_apps, null)
        val etSearch = dialogView.findViewById<EditText>(R.id.etSearchApps)
        val rv = dialogView.findViewById<RecyclerView>(R.id.rvHiddenApps)

        val selected = store.loadConfig().hiddenAppKeys.toMutableSet()
        val pickAdapter = PickerAdapter(repo, allApps, selected)
        rv.layoutManager = LinearLayoutManager(this)
        rv.adapter = pickAdapter

        etSearch.addTextChangedListener(object : TextWatcher {
            override fun beforeTextChanged(s: CharSequence?, start: Int, count: Int, after: Int) = Unit
            override fun onTextChanged(s: CharSequence?, start: Int, before: Int, count: Int) = Unit
            override fun afterTextChanged(s: Editable?) {
                pickAdapter.filter(s?.toString()?.trim()?.lowercase().orEmpty())
            }
        })

        activeDialog?.dismiss()
        activeDialog = AlertDialog.Builder(this)
            .setTitle(R.string.menu_hidden_apps)
            .setView(dialogView)
            .setNegativeButton(android.R.string.cancel, null)
            .setPositiveButton(R.string.save) { _, _ ->
                store.updateConfig { it.copy(hiddenAppKeys = selected.toSet()) }
                refreshHiddenList()
                val appCtx = applicationContext
                FrequentAppsApp.appScope.launch {
                    FrequentAppsWidgetProvider.refreshAll(appCtx, syncUsage = false)
                }
            }
            .show()
    }

    private class HiddenListAdapter(
        private val repo: AppDrawerRepository,
        private val onLaunch: (DrawerApp) -> Unit,
        private val onUnhide: (DrawerApp) -> Unit
    ) : RecyclerView.Adapter<HiddenListAdapter.VH>() {

        private var items: List<DrawerApp> = emptyList()

        fun submit(newItems: List<DrawerApp>) {
            items = newItems
            notifyDataSetChanged()
        }

        override fun onCreateViewHolder(parent: ViewGroup, viewType: Int): VH {
            val view = LayoutInflater.from(parent.context)
                .inflate(R.layout.item_drawer_hidden_app, parent, false)
            return VH(view)
        }

        override fun getItemCount(): Int = items.size

        override fun onBindViewHolder(holder: VH, position: Int) {
            val app = items[position]
            holder.ivIcon.setImageDrawable(repo.getIcon(app))
            holder.tvLabel.text = app.label
            holder.tvPkg.text = app.packageName
            holder.itemView.setOnClickListener { onLaunch(app) }
            holder.btnUnhide.setOnClickListener { onUnhide(app) }
        }

        class VH(itemView: View) : RecyclerView.ViewHolder(itemView) {
            val ivIcon: ImageView = itemView.findViewById(R.id.ivHiddenIcon)
            val tvLabel: TextView = itemView.findViewById(R.id.tvHiddenLabel)
            val tvPkg: TextView = itemView.findViewById(R.id.tvHiddenPkg)
            val btnUnhide: Button = itemView.findViewById(R.id.btnUnhideApp)
        }
    }

    private class PickerAdapter(
        private val repo: AppDrawerRepository,
        private val allApps: List<DrawerApp>,
        private val selectedKeys: MutableSet<String>
    ) : RecyclerView.Adapter<PickerAdapter.VH>() {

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
            holder.cb.isChecked = AppDrawerOrganizer.isHidden(app, selectedKeys)
            holder.cb.setOnCheckedChangeListener { _, checked ->
                if (checked) {
                    selectedKeys.add(app.key)
                } else {
                    selectedKeys.remove(app.key)
                    selectedKeys.remove(app.packageName)
                }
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
}
