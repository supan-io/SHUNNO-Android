package com.shunno.app.ui

import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.widget.TextView
import androidx.recyclerview.widget.RecyclerView
import com.shunno.app.R
import com.shunno.app.data.Conversation

class ConversationsAdapter(
    private val onClick: (Conversation) -> Unit,
    private val onDelete: (Conversation) -> Unit
) : RecyclerView.Adapter<ConversationsAdapter.Holder>() {

    private val items = ArrayList<Conversation>()

    fun submit(newItems: List<Conversation>) {
        items.clear()
        items.addAll(newItems)
        notifyDataSetChanged()
    }

    override fun onCreateViewHolder(parent: ViewGroup, viewType: Int): Holder {
        val view = LayoutInflater.from(parent.context)
            .inflate(R.layout.item_conversation, parent, false)
        return Holder(view)
    }

    override fun onBindViewHolder(holder: Holder, position: Int) {
        holder.bind(items[position])
    }

    override fun getItemCount(): Int = items.size

    inner class Holder(itemView: View) : RecyclerView.ViewHolder(itemView) {
        private val titleView: TextView = itemView.findViewById(R.id.conversationTitle)
        private val deleteButton: View = itemView.findViewById(R.id.deleteButton)

        fun bind(item: Conversation) {
            titleView.text = item.title.ifBlank { "New Chat" }
            itemView.setOnClickListener { onClick(item) }
            itemView.setOnLongClickListener {
                onDelete(item)
                true
            }
            deleteButton.setOnClickListener { onDelete(item) }
        }
    }
}
