package com.frequentapps.widget.drawer

import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.widget.Button
import android.widget.GridLayout
import android.widget.ImageView
import android.widget.TextView
import androidx.recyclerview.widget.RecyclerView
import com.frequentapps.widget.R

class DrawerAdapter(
    private val repo: AppDrawerRepository,
    private val onAppClick: (DrawerApp) -> Unit,
    private val onAppLongClick: (DrawerApp, View) -> Unit,
    private val onFolderClick: (DrawerEntry.FolderItem) -> Unit,
    private val onFolderLongClick: (DrawerEntry.FolderItem, View) -> Unit,
    private val onPrivateUnlockToggle: (lock: Boolean) -> Unit,
    private val onPrivateSettingsClick: () -> Unit,
    private val onPrivateDefaultHomeClick: () -> Unit
) : RecyclerView.Adapter<RecyclerView.ViewHolder>() {

    var items: List<DrawerEntry> = emptyList()
        private set

    var iconSizeDp: Int = 50
        private set

    var columns: Int = 5
        private set

    fun submit(newItems: List<DrawerEntry>, newIconSizeDp: Int, newColumns: Int) {
        items = newItems
        iconSizeDp = newIconSizeDp
        columns = newColumns
        notifyDataSetChanged()
    }

    override fun getItemCount(): Int = items.size

    override fun getItemViewType(position: Int): Int = when (items[position]) {
        is DrawerEntry.AppItem -> TYPE_APP
        is DrawerEntry.FolderItem -> TYPE_FOLDER
        is DrawerEntry.Divider -> TYPE_DIVIDER
        is DrawerEntry.PrivateSpaceSection -> TYPE_PRIVATE_SPACE
    }

    override fun onCreateViewHolder(parent: ViewGroup, viewType: Int): RecyclerView.ViewHolder {
        val inflater = LayoutInflater.from(parent.context)
        return when (viewType) {
            TYPE_APP -> AppVH(inflater.inflate(R.layout.item_drawer_app, parent, false))
            TYPE_FOLDER -> FolderVH(inflater.inflate(R.layout.item_drawer_folder, parent, false))
            TYPE_DIVIDER -> DividerVH(inflater.inflate(R.layout.item_drawer_divider, parent, false))
            else -> PrivateSpaceVH(inflater.inflate(R.layout.item_drawer_private_space, parent, false))
        }
    }

    override fun onBindViewHolder(holder: RecyclerView.ViewHolder, position: Int) {
        val density = holder.itemView.resources.displayMetrics.density
        val iconPx = (iconSizeDp * density).toInt()
        when (val entry = items[position]) {
            is DrawerEntry.AppItem -> (holder as AppVH).bind(entry.app, iconPx)
            is DrawerEntry.FolderItem -> (holder as FolderVH).bind(entry, iconPx)
            is DrawerEntry.Divider -> Unit
            is DrawerEntry.PrivateSpaceSection -> (holder as PrivateSpaceVH).bind(entry.state, iconPx)
        }
    }

    private inner class AppVH(itemView: View) : RecyclerView.ViewHolder(itemView) {
        private val ivIcon: ImageView = itemView.findViewById(R.id.ivDrawerAppIcon)
        private val tvLabel: TextView = itemView.findViewById(R.id.tvDrawerAppLabel)

        fun bind(app: DrawerApp, iconPx: Int) {
            val lp = ivIcon.layoutParams
            if (lp.width != iconPx || lp.height != iconPx) {
                lp.width = iconPx
                lp.height = iconPx
                ivIcon.layoutParams = lp
            }
            ivIcon.setImageDrawable(repo.getIcon(app))
            tvLabel.text = app.label
            itemView.contentDescription = app.label
            itemView.setOnClickListener { onAppClick(app) }
            itemView.setOnLongClickListener {
                onAppLongClick(app, itemView)
                true
            }
        }
    }

    private inner class FolderVH(itemView: View) : RecyclerView.ViewHolder(itemView) {
        private val ivFolder: ImageView = itemView.findViewById(R.id.ivDrawerFolderIcon)
        private val tvName: TextView = itemView.findViewById(R.id.tvDrawerFolderName)

        fun bind(item: DrawerEntry.FolderItem, iconPx: Int) {
            val lp = ivFolder.layoutParams
            if (lp.width != iconPx || lp.height != iconPx) {
                lp.width = iconPx
                lp.height = iconPx
                ivFolder.layoutParams = lp
            }
            ivFolder.setImageDrawable(
                FolderIconRenderer.render(itemView.context, item.apps, repo, iconPx)
            )
            tvName.text = item.folder.name
            itemView.contentDescription = item.folder.name
            itemView.setOnClickListener { onFolderClick(item) }
            itemView.setOnLongClickListener {
                onFolderLongClick(item, itemView)
                true
            }
        }
    }

    private class DividerVH(itemView: View) : RecyclerView.ViewHolder(itemView)

    private inner class PrivateSpaceVH(itemView: View) : RecyclerView.ViewHolder(itemView) {
        private val tvStatus: TextView = itemView.findViewById(R.id.tvPrivateStatus)
        private val btnAction: Button = itemView.findViewById(R.id.btnPrivateAction)
        private val btnSecondary: Button = itemView.findViewById(R.id.btnPrivateSecondary)
        private val gridPrivate: GridLayout = itemView.findViewById(R.id.gridPrivateApps)

        fun bind(state: PrivateSpaceState, iconPx: Int) {
            gridPrivate.removeAllViews()
            when (state) {
                is PrivateSpaceState.NativeUnlocked -> {
                    tvStatus.setText(R.string.private_space_unlocked_desc)
                    btnAction.setText(R.string.private_space_lock)
                    btnAction.visibility = View.VISIBLE
                    btnAction.setOnClickListener { onPrivateUnlockToggle(true) }
                    btnSecondary.visibility = View.GONE

                    if (state.apps.isNotEmpty()) {
                        gridPrivate.visibility = View.VISIBLE
                        gridPrivate.columnCount = columns
                        val inflater = LayoutInflater.from(itemView.context)
                        for (app in state.apps) {
                            val cell = inflater.inflate(R.layout.item_drawer_app, gridPrivate, false)
                            val iv = cell.findViewById<ImageView>(R.id.ivDrawerAppIcon)
                            val tv = cell.findViewById<TextView>(R.id.tvDrawerAppLabel)
                            iv.layoutParams = iv.layoutParams.apply {
                                width = iconPx
                                height = iconPx
                            }
                            iv.setImageDrawable(repo.getIcon(app))
                            tv.text = app.label
                            cell.setOnClickListener { onAppClick(app) }
                            val params = GridLayout.LayoutParams().apply {
                                width = 0
                                columnSpec = GridLayout.spec(GridLayout.UNDEFINED, 1f)
                            }
                            gridPrivate.addView(cell, params)
                        }
                    } else {
                        gridPrivate.visibility = View.GONE
                    }
                }
                is PrivateSpaceState.NativeLocked -> {
                    tvStatus.setText(R.string.private_space_locked_desc)
                    btnAction.setText(R.string.private_space_unlock)
                    btnAction.visibility = View.VISIBLE
                    btnAction.setOnClickListener { onPrivateUnlockToggle(false) }
                    btnSecondary.visibility = View.GONE
                    gridPrivate.visibility = View.GONE
                }
                is PrivateSpaceState.RestrictedByDefaultLauncher -> {
                    tvStatus.setText(R.string.private_space_restricted_desc)
                    btnAction.setText(R.string.private_space_settings_btn)
                    btnAction.visibility = View.VISIBLE
                    btnAction.setOnClickListener { onPrivateSettingsClick() }
                    btnSecondary.setText(R.string.private_space_pixel_home_btn)
                    btnSecondary.visibility = View.VISIBLE
                    btnSecondary.setOnClickListener { onPrivateDefaultHomeClick() }
                    gridPrivate.visibility = View.GONE
                }
                PrivateSpaceState.NotConfigured -> {
                    gridPrivate.visibility = View.GONE
                }
            }
        }
    }

    companion object {
        const val TYPE_APP = 0
        const val TYPE_FOLDER = 1
        const val TYPE_DIVIDER = 2
        const val TYPE_PRIVATE_SPACE = 3
    }
}
