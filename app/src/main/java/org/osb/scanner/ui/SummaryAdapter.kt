package org.osb.scanner.ui

import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import androidx.recyclerview.widget.RecyclerView
import org.osb.scanner.databinding.ItemSummaryBinding

/** A single header row above the app list. */
class SummaryAdapter : RecyclerView.Adapter<SummaryAdapter.Holder>() {

    class Holder(val binding: ItemSummaryBinding) : RecyclerView.ViewHolder(binding.root)

    var text: String = ""
        set(value) {
            if (field != value) {
                field = value
                notifyItemChanged(0)
            }
        }

    override fun getItemCount(): Int = 1

    override fun onCreateViewHolder(parent: ViewGroup, viewType: Int): Holder =
        Holder(ItemSummaryBinding.inflate(LayoutInflater.from(parent.context), parent, false))

    override fun onBindViewHolder(holder: Holder, position: Int) {
        holder.binding.root.visibility = if (text.isEmpty()) View.GONE else View.VISIBLE
        holder.binding.body.text = text
    }
}
