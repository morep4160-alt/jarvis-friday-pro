package com.jarvisfriday.app.ui

import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.widget.ImageButton
import android.widget.TextView
import androidx.recyclerview.widget.RecyclerView
import com.jarvisfriday.app.R
import com.jarvisfriday.app.model.MemoryEntry
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

class MemoryAdapter(
    private val onDelete: (MemoryEntry) -> Unit
) : RecyclerView.Adapter<MemoryAdapter.ViewHolder>() {

    private val items = mutableListOf<MemoryEntry>()
    private val dateFmt = SimpleDateFormat("dd MMM, hh:mm a", Locale.US)

    fun submitList(newList: List<MemoryEntry>) {
        items.clear()
        items.addAll(newList)
        notifyDataSetChanged()
    }

    override fun onCreateViewHolder(parent: ViewGroup, viewType: Int): ViewHolder {
        val view = LayoutInflater.from(parent.context).inflate(R.layout.item_simple_row, parent, false)
        return ViewHolder(view)
    }

    override fun getItemCount(): Int = items.size

    override fun onBindViewHolder(holder: ViewHolder, position: Int) {
        val item = items[position]
        holder.title.text = item.fact
        holder.subtitle.text = "Saved • ${dateFmt.format(Date(item.createdAt))}"
        holder.deleteBtn.setOnClickListener { onDelete(item) }
    }

    class ViewHolder(itemView: View) : RecyclerView.ViewHolder(itemView) {
        val title: TextView = itemView.findViewById(R.id.tvRowTitle)
        val subtitle: TextView = itemView.findViewById(R.id.tvRowSubtitle)
        val deleteBtn: ImageButton = itemView.findViewById(R.id.btnRowDelete)
    }
}
