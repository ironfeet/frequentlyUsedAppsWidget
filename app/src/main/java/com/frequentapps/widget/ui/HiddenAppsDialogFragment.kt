package com.frequentapps.widget.ui

import android.app.Dialog
import android.content.pm.PackageManager
import android.graphics.drawable.Drawable
import android.os.Bundle
import android.text.Editable
import android.text.TextWatcher
import android.view.LayoutInflater
import android.view.ViewGroup
import androidx.appcompat.app.AlertDialog
import androidx.fragment.app.DialogFragment
import androidx.lifecycle.lifecycleScope
import androidx.recyclerview.widget.LinearLayoutManager
import androidx.recyclerview.widget.RecyclerView
import com.frequentapps.widget.R
import com.frequentapps.widget.data.PrefsStore
import com.frequentapps.widget.data.UsageRepository
import com.frequentapps.widget.databinding.DialogHiddenAppsBinding
import com.frequentapps.widget.databinding.ItemHiddenAppBinding
import com.frequentapps.widget.model.InstalledApp
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

class HiddenAppsDialogFragment : DialogFragment() {

    interface Listener {
        fun onHiddenAppsUpdated()
    }

    private var allApps: List<InstalledApp> = emptyList()
    private var hiddenSet: MutableSet<String> = mutableSetOf()
    private lateinit var adapter: HiddenAppsAdapter

    override fun onCreateDialog(savedInstanceState: Bundle?): Dialog {
        val ctx = requireContext()
        val binding = DialogHiddenAppsBinding.inflate(layoutInflater)
        val prefs = PrefsStore(ctx)
        hiddenSet = prefs.loadConfig().hiddenPackages.toMutableSet()

        adapter = HiddenAppsAdapter(ctx.packageManager, hiddenSet) { pkg, checked ->
            if (checked) hiddenSet.add(pkg) else hiddenSet.remove(pkg)
        }

        binding.rvHiddenApps.layoutManager = LinearLayoutManager(ctx)
        binding.rvHiddenApps.adapter = adapter

        binding.etSearchApps.addTextChangedListener(object : TextWatcher {
            override fun beforeTextChanged(s: CharSequence?, start: Int, count: Int, after: Int) = Unit
            override fun onTextChanged(s: CharSequence?, start: Int, before: Int, count: Int) = Unit
            override fun afterTextChanged(s: Editable?) {
                filterApps(s?.toString().orEmpty())
            }
        })

        lifecycleScope.launch {
            val repo = UsageRepository(ctx)
            val launchers = withContext(Dispatchers.IO) { repo.queryLauncherPackages() }
            val loaded = withContext(Dispatchers.IO) {
                repo.queryInstalledLaunchableApps().filter {
                    it.packageName != ctx.packageName && it.packageName !in launchers
                }
            }
            allApps = loaded
            filterApps(binding.etSearchApps.text?.toString().orEmpty())
        }

        return AlertDialog.Builder(ctx)
            .setTitle(R.string.hidden_apps_title)
            .setView(binding.root)
            .setNeutralButton(R.string.clear_all) { _, _ ->
                prefs.updateConfig { it.copy(hiddenPackages = emptySet()) }
                (activity as? Listener)?.onHiddenAppsUpdated()
            }
            .setNegativeButton(android.R.string.cancel, null)
            .setPositiveButton(R.string.save) { _, _ ->
                prefs.updateConfig { it.copy(hiddenPackages = hiddenSet.toSet()) }
                (activity as? Listener)?.onHiddenAppsUpdated()
            }
            .create()
    }

    private fun filterApps(query: String) {
        val q = query.trim().lowercase()
        val filtered = if (q.isEmpty()) {
            allApps
        } else {
            allApps.filter {
                it.label.lowercase().contains(q) || it.packageName.lowercase().contains(q)
            }
        }
        adapter.submit(filtered)
    }

    private class HiddenAppsAdapter(
        private val pm: PackageManager,
        private val hiddenSet: Set<String>,
        private val onToggle: (String, Boolean) -> Unit
    ) : RecyclerView.Adapter<HiddenAppsAdapter.VH>() {

        private var items: List<InstalledApp> = emptyList()
        private val iconMemo = HashMap<String, Drawable>()

        fun submit(newItems: List<InstalledApp>) {
            items = newItems
            notifyDataSetChanged()
        }

        override fun onCreateViewHolder(parent: ViewGroup, viewType: Int): VH {
            val binding = ItemHiddenAppBinding.inflate(
                LayoutInflater.from(parent.context),
                parent,
                false
            )
            return VH(binding)
        }

        override fun getItemCount(): Int = items.size

        override fun onBindViewHolder(holder: VH, position: Int) {
            val app = items[position]
            val b = holder.binding
            b.tvAppLabel.text = app.label
            b.tvAppPackage.text = app.packageName
            val icon = iconMemo.getOrPut(app.packageName) {
                runCatching { pm.getApplicationIcon(app.packageName) }
                    .getOrElse { pm.defaultActivityIcon }
            }
            b.ivAppIcon.setImageDrawable(icon)
            b.cbHidden.setOnCheckedChangeListener(null)
            b.cbHidden.isChecked = app.packageName in hiddenSet
            b.cbHidden.setOnCheckedChangeListener { _, isChecked ->
                onToggle(app.packageName, isChecked)
            }
            b.root.setOnClickListener {
                b.cbHidden.isChecked = !b.cbHidden.isChecked
            }
        }

        class VH(val binding: ItemHiddenAppBinding) : RecyclerView.ViewHolder(binding.root)
    }
}
