package org.osb.scanner.ui

import android.content.Context
import android.view.LayoutInflater
import android.view.ViewGroup
import androidx.recyclerview.widget.DiffUtil
import androidx.recyclerview.widget.ListAdapter
import androidx.recyclerview.widget.RecyclerView
import org.osb.scanner.R
import org.osb.scanner.core.GmsCatalog
import org.osb.scanner.databinding.ItemAppBinding

private val APP_DIFF = object : DiffUtil.ItemCallback<AppRow>() {
    override fun areItemsTheSame(oldItem: AppRow, newItem: AppRow) = oldItem.packageName == newItem.packageName
    override fun areContentsTheSame(oldItem: AppRow, newItem: AppRow) = oldItem == newItem
}

class AppAdapter : ListAdapter<AppRow, AppAdapter.Holder>(APP_DIFF) {

    class Holder(val binding: ItemAppBinding) : RecyclerView.ViewHolder(binding.root)

    override fun onCreateViewHolder(parent: ViewGroup, viewType: Int): Holder =
        Holder(ItemAppBinding.inflate(LayoutInflater.from(parent.context), parent, false))

    override fun onBindViewHolder(holder: Holder, position: Int) {
        val row = getItem(position)
        val context = holder.itemView.context
        holder.binding.name.text = row.label
        holder.binding.pkg.text = row.packageName
        holder.binding.detail.text = detailText(context, row)
    }

    private fun detailText(context: Context, row: AppRow): String {
        if (row.error != null) return context.getString(R.string.row_error, row.error)
        if (row.counts.isEmpty()) return context.getString(R.string.row_no_deps)

        val language = context.resources.configuration.locales[0].language
        return row.counts.joinToString("\n") { c ->
            val label = GmsCatalog.default.label(c.categoryId, language)
            if (c.referencedOnlyTypes > 0) {
                context.getString(R.string.count_with_ref, label, c.definedClasses, c.referencedOnlyTypes)
            } else {
                context.getString(R.string.count_defined, label, c.definedClasses)
            }
        }
    }
}
