package com.shunno.app.ui

import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.widget.TextView
import androidx.recyclerview.widget.RecyclerView
import com.shunno.app.R
import com.shunno.app.data.Note
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

class NotesAdapter(
    private val onClick: (Note) -> Unit,
    private val onDelete: (Note) -> Unit
) : RecyclerView.Adapter<NotesAdapter.Holder>() {

    private val items = ArrayList<Note>()

    fun submit(newItems: List<Note>) {
        items.clear()
        items.addAll(newItems)
        notifyDataSetChanged()
    }

    override fun onCreateViewHolder(parent: ViewGroup, viewType: Int): Holder {
        val view = LayoutInflater.from(parent.context)
            .inflate(R.layout.item_note, parent, false)
        return Holder(view)
    }

    override fun onBindViewHolder(holder: Holder, position: Int) {
        holder.bind(items[position])
    }

    override fun getItemCount(): Int = items.size

    inner class Holder(itemView: View) : RecyclerView.ViewHolder(itemView) {
        private val titleView: TextView = itemView.findViewById(R.id.noteTitle)
        private val timeView: TextView = itemView.findViewById(R.id.noteTime)
        private val deleteView: TextView = itemView.findViewById(R.id.noteDelete)

        fun bind(item: Note) {
            titleView.text = noteTitle(item.content)
            timeView.text = formatTime(item.updatedAt)
            itemView.setOnClickListener { onClick(item) }
            deleteView.setOnClickListener { onDelete(item) }
        }
    }

    private companion object {
        val FORMAT = SimpleDateFormat("MMM d, HH:mm", Locale.getDefault())

        fun formatTime(time: Long): String = FORMAT.format(Date(time))

        fun noteTitle(content: String): String {
            val firstLine = content.lineSequence()
                .firstOrNull { it.isNotBlank() }
                ?.trim()
                ?: return "Untitled note"
            return if (firstLine.length <= 60) {
                firstLine
            } else {
                firstLine.substring(0, 60).trimEnd() + "..."
            }
        }
    }
}
