package com.jarvisfriday.app.ui

import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.widget.ImageButton
import android.widget.TextView
import androidx.recyclerview.widget.RecyclerView
import com.jarvisfriday.app.R

class DashboardItemAdapter(
    private val onItemClick: (RowItem) -> Unit,
    private val onDeleteClick: (RowItem) -> Unit
) : RecyclerView.Adapter<DashboardItemAdapter.ViewHolder>() {

    data class RowItem(
        val id: String,
        val title: String,
        val subtitle: String,
        val isHighlighted: Boolean = false
    )

    private val items = mutableListOf<RowItem>()

    fun submitList(newItems: List<RowItem>) {
        items.clear()
        items.addAll(newItems)
        notifyDataSetChanged()
    }

    override fun onCreateViewHolder(parent: ViewGroup, viewType: Int): ViewHolder {
        val view = LayoutInflater.from(parent.context).inflate(R.layout.item_simple_row, parent, false)
        return ViewHolder(view)
    }

    override fun getItemCount(): Int = items.size

    override fun onBindViewHolder(holder: ViewHolder, position: Int) {
        val item = items[position]
        holder.title.text = item.title
        holder.subtitle.text = item.subtitle
        holder.itemView.alpha = if (item.isHighlighted) 0.65f else 1.0f
        holder.itemView.setOnClickListener { onItemClick(item) }
        holder.deleteBtn.setOnClickListener { onDeleteClick(item) }
    }

    class ViewHolder(itemView: View) : RecyclerView.ViewHolder(itemView) {
        val title: TextView = itemView.findViewById(R.id.tvRowTitle)
        val subtitle: TextView = itemView.findViewById(R.id.tvRowSubtitle)
        val deleteBtn: ImageButton = itemView.findViewById(R.id.btnRowDelete)
    }
}
