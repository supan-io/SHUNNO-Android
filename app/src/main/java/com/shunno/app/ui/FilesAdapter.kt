package com.shunno.app.ui

import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.widget.TextView
import androidx.documentfile.provider.DocumentFile
import androidx.recyclerview.widget.RecyclerView
import com.shunno.app.R
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

data class FileEntry(
    val doc: DocumentFile,
    val name: String,
    val isDirectory: Boolean,
    val size: Long,
    val modified: Long,
    val mime: String?
)

class FilesAdapter(
    private val onFolderClick: (FileEntry) -> Unit,
    private val onFileMenu: (FileEntry) -> Unit
) : RecyclerView.Adapter<FilesAdapter.Holder>() {

    private val items = ArrayList<FileEntry>()

    fun submit(newItems: List<FileEntry>) {
        items.clear()
        items.addAll(newItems)
        notifyDataSetChanged()
    }

    override fun onCreateViewHolder(parent: ViewGroup, viewType: Int): Holder {
        val view = LayoutInflater.from(parent.context)
            .inflate(R.layout.item_file, parent, false)
        return Holder(view)
    }

    override fun onBindViewHolder(holder: Holder, position: Int) {
        holder.bind(items[position])
    }

    override fun getItemCount(): Int = items.size

    inner class Holder(itemView: View) : RecyclerView.ViewHolder(itemView) {
        private val iconView: TextView = itemView.findViewById(R.id.fileIcon)
        private val nameView: TextView = itemView.findViewById(R.id.fileName)
        private val metaView: TextView = itemView.findViewById(R.id.fileMeta)
        private val moreView: TextView = itemView.findViewById(R.id.fileMore)

        fun bind(item: FileEntry) {
            iconView.text = iconFor(item)
            nameView.text = item.name
            if (item.isDirectory) {
                metaView.text = "Folder"
                moreView.visibility = View.GONE
            } else {
                val parts = ArrayList<String>()
                parts.add(formatSize(item.size))
                if (item.modified > 0) parts.add(FORMAT.format(Date(item.modified)))
                metaView.text = parts.joinToString(" · ")
                moreView.visibility = View.VISIBLE
            }
            itemView.setOnClickListener {
                if (item.isDirectory) onFolderClick(item) else onFileMenu(item)
            }
            moreView.setOnClickListener { onFileMenu(item) }
        }
    }

    private companion object {
        val FORMAT = SimpleDateFormat("MMM d, HH:mm", Locale.getDefault())

        fun iconFor(item: FileEntry): String {
            if (item.isDirectory) return "📁"
            val mime = item.mime.orEmpty().lowercase()
            val name = item.name.lowercase()
            return when {
                mime.startsWith("image/") -> "🖼️"
                mime.startsWith("video/") -> "🎬"
                mime.startsWith("audio/") -> "🎵"
                mime.contains("pdf") -> "📄"
                mime.contains("zip") || mime.contains("compressed") ||
                    name.endsWith(".zip") || name.endsWith(".rar") || name.endsWith(".7z") -> "🗜️"
                mime.startsWith("text/") || name.endsWith(".txt") || name.endsWith(".md") -> "📝"
                name.endsWith(".apk") -> "📦"
                else -> "📄"
            }
        }

        fun formatSize(bytes: Long): String {
            val kb = 1024.0
            val mb = kb * 1024.0
            val gb = mb * 1024.0
            return when {
                bytes >= gb -> String.format(Locale.US, "%.1f GB", bytes / gb)
                bytes >= mb -> String.format(Locale.US, "%.1f MB", bytes / mb)
                bytes >= kb -> String.format(Locale.US, "%.0f KB", bytes / kb)
                else -> "$bytes B"
            }
        }
    }
}
