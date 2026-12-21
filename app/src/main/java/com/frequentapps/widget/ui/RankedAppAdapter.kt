package com.frequentapps.widget.ui

import android.content.pm.PackageManager
import android.graphics.drawable.Drawable
import android.view.LayoutInflater
import android.view.ViewGroup
import androidx.recyclerview.widget.DiffUtil
import androidx.recyclerview.widget.ListAdapter
import androidx.recyclerview.widget.RecyclerView
import com.frequentapps.widget.databinding.ItemRankedAppBinding
import com.frequentapps.widget.model.RankedApp
import java.util.Locale

class RankedAppAdapter(
    private val pm: PackageManager,
    private val onHideClick: (RankedApp) -> Unit
) : ListAdapter<RankedApp, RankedAppAdapter.ViewHolder>(DIFF) {

    private val iconMemo = HashMap<String, Drawable>()

    override fun onCreateViewHolder(parent: ViewGroup, viewType: Int): ViewHolder {
        val binding = ItemRankedAppBinding.inflate(
            LayoutInflater.from(parent.context),
            parent,
            false
        )
        return ViewHolder(binding)
    }

    override fun onBindViewHolder(holder: ViewHolder, position: Int) {
        val item = getItem(position)
        val b = holder.binding
        b.tvRank.text = String.format(Locale.US, "%d", position + 1)
        b.tvAppName.text = item.label
        b.tvAppStats.text = String.format(
            Locale.US,
            "Score %.2f  ·  7d: %d  ·  30d: %d",
            item.score,
            item.launches7d,
            item.launches30d
        )

        val icon = iconMemo.getOrPut(item.packageName) {
            runCatching { pm.getApplicationIcon(item.packageName) }
                .getOrElse { pm.defaultActivityIcon }
        }
        b.ivAppIcon.setImageDrawable(icon)
        b.btnHideApp.setOnClickListener { onHideClick(item) }
    }

    class ViewHolder(val binding: ItemRankedAppBinding) : RecyclerView.ViewHolder(binding.root)

    companion object {
        private val DIFF = object : DiffUtil.ItemCallback<RankedApp>() {
            override fun areItemsTheSame(oldItem: RankedApp, newItem: RankedApp): Boolean =
                oldItem.packageName == newItem.packageName

            override fun areContentsTheSame(oldItem: RankedApp, newItem: RankedApp): Boolean =
                oldItem == newItem
        }
    }
}
