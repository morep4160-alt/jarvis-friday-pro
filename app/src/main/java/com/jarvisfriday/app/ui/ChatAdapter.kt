package com.jarvisfriday.app.ui

import android.graphics.Color
import android.graphics.drawable.GradientDrawable
import android.view.Gravity
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.widget.LinearLayout
import android.widget.TextView
import androidx.recyclerview.widget.RecyclerView
import com.jarvisfriday.app.R
import com.jarvisfriday.app.model.ChatMessage
import com.jarvisfriday.app.model.Persona

class ChatAdapter : RecyclerView.Adapter<ChatAdapter.MessageViewHolder>() {
    private val items = mutableListOf<ChatMessage>()

    fun submitList(newItems: List<ChatMessage>) {
        items.clear()
        items.addAll(newItems)
        notifyDataSetChanged()
    }

    fun appendMessage(message: ChatMessage) {
        items.add(message)
        notifyItemInserted(items.size - 1)
    }

    fun clear() {
        items.clear()
        notifyDataSetChanged()
    }

    override fun onCreateViewHolder(parent: ViewGroup, viewType: Int): MessageViewHolder {
        val view = LayoutInflater.from(parent.context).inflate(R.layout.item_chat_message, parent, false)
        return MessageViewHolder(view)
    }

    override fun getItemCount(): Int = items.size

    override fun onBindViewHolder(holder: MessageViewHolder, position: Int) {
        holder.bind(items[position])
    }

    class MessageViewHolder(itemView: View) : RecyclerView.ViewHolder(itemView) {
        private val rootRow: LinearLayout = itemView.findViewById(R.id.chatRow)
        private val bubble: LinearLayout = itemView.findViewById(R.id.chatBubble)
        private val speakerLabel: TextView = itemView.findViewById(R.id.tvSpeaker)
        private val messageText: TextView = itemView.findViewById(R.id.tvMessage)

        fun bind(msg: ChatMessage) {
            val isUser = msg.role == "user"
            rootRow.gravity = if (isUser) Gravity.END else Gravity.START
            messageText.text = msg.content

            val density = itemView.resources.displayMetrics.density
            val radius = 16f * density

            if (isUser) {
                speakerLabel.visibility = View.GONE
                messageText.setTextColor(Color.WHITE)
                bubble.background = GradientDrawable().apply {
                    shape = GradientDrawable.RECTANGLE
                    cornerRadius = radius
                    setColor(Color.parseColor("#1D222B"))
                    setStroke((1 * density).toInt(), Color.parseColor("#2E3746"))
                }
            } else {
                val accent = msg.persona.accentColor
                speakerLabel.visibility = View.VISIBLE
                speakerLabel.text = msg.persona.displayName
                speakerLabel.setTextColor(accent)
                messageText.setTextColor(Color.parseColor("#F1F5F9"))

                val bgHex = if (msg.persona == Persona.JARVIS) "#071B24" else "#230B17"
                bubble.background = GradientDrawable().apply {
                    shape = GradientDrawable.RECTANGLE
                    cornerRadius = radius
                    setColor(Color.parseColor(bgHex))
                    setStroke(
                        (1 * density).toInt(),
                        Color.argb(120, Color.red(accent), Color.green(accent), Color.blue(accent))
                    )
                }
            }
        }
    }
}
