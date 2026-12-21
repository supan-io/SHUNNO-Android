package com.shunno.app.ui

import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.widget.TextView
import androidx.recyclerview.widget.RecyclerView
import com.shunno.app.R
import com.shunno.app.data.Video
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

class VideosAdapter(
    private val onClick: (Video) -> Unit
) : RecyclerView.Adapter<VideosAdapter.Holder>() {

    private val items = ArrayList<Video>()

    fun submit(newItems: List<Video>) {
        items.clear()
        items.addAll(newItems)
        notifyDataSetChanged()
    }

    override fun onCreateViewHolder(parent: ViewGroup, viewType: Int): Holder {
        val view = LayoutInflater.from(parent.context)
            .inflate(R.layout.item_video, parent, false)
        return Holder(view)
    }

    override fun onBindViewHolder(holder: Holder, position: Int) {
        holder.bind(items[position])
    }

    override fun getItemCount(): Int = items.size

    inner class Holder(itemView: View) : RecyclerView.ViewHolder(itemView) {
        private val nameView: TextView = itemView.findViewById(R.id.videoName)
        private val metaView: TextView = itemView.findViewById(R.id.videoMeta)

        fun bind(item: Video) {
            nameView.text = item.name
            val parts = ArrayList<String>()
            if (item.durationMs > 0) parts.add(formatDuration(item.durationMs))
            if (item.sizeBytes > 0) parts.add(formatSize(item.sizeBytes))
            parts.add(FORMAT.format(Date(item.createdAt)))
            metaView.text = parts.joinToString(" · ")
            itemView.setOnClickListener { onClick(item) }
        }
    }

    private companion object {
        val FORMAT = SimpleDateFormat("MMM d, HH:mm", Locale.getDefault())

        fun formatDuration(ms: Long): String {
            val totalSeconds = ms / 1000
            val hours = totalSeconds / 3600
            val minutes = (totalSeconds % 3600) / 60
            val seconds = totalSeconds % 60
            return if (hours > 0) {
                String.format(Locale.US, "%d:%02d:%02d", hours, minutes, seconds)
            } else {
                String.format(Locale.US, "%d:%02d", minutes, seconds)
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
