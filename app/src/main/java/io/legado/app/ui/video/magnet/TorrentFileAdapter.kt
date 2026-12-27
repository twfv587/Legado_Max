package io.legado.app.ui.video.magnet

import android.view.LayoutInflater
import android.view.ViewGroup
import androidx.core.view.isVisible
import androidx.recyclerview.widget.DiffUtil
import androidx.recyclerview.widget.ListAdapter
import androidx.recyclerview.widget.RecyclerView
import io.legado.app.databinding.ItemMagnetFileBinding
import io.legado.app.torrent.MagnetTorrentEngine.TorrentFile
import java.util.Locale

class TorrentFileAdapter(
    private val onPlay: (TorrentFile) -> Unit,
) : ListAdapter<TorrentFile, TorrentFileAdapter.FileViewHolder>(DIFF) {

    override fun onCreateViewHolder(parent: ViewGroup, viewType: Int): FileViewHolder {
        val binding = ItemMagnetFileBinding.inflate(
            LayoutInflater.from(parent.context),
            parent,
            false,
        )
        return FileViewHolder(binding, onPlay)
    }

    override fun onBindViewHolder(holder: FileViewHolder, position: Int) {
        holder.bind(getItem(position))
    }

    class FileViewHolder(
        private val binding: ItemMagnetFileBinding,
        private val onPlay: (TorrentFile) -> Unit,
    ) : RecyclerView.ViewHolder(binding.root) {

        fun bind(file: TorrentFile) {
            binding.tvName.text = file.name
            binding.tvPath.text = file.path
            binding.tvSize.text = formatSize(file.sizeBytes)
            binding.btnPlay.isVisible = file.isVideo
            binding.tvKind.isVisible = !file.isVideo
            binding.btnPlay.setOnClickListener { onPlay(file) }
        }
    }

    companion object {
        private val DIFF = object : DiffUtil.ItemCallback<TorrentFile>() {
            override fun areItemsTheSame(oldItem: TorrentFile, newItem: TorrentFile): Boolean {
                return oldItem.index == newItem.index && oldItem.path == newItem.path
            }

            override fun areContentsTheSame(oldItem: TorrentFile, newItem: TorrentFile): Boolean {
                return oldItem == newItem
            }
        }

        private fun formatSize(bytes: Long): String {
            val units = arrayOf("B", "KB", "MB", "GB", "TB")
            var size = bytes.coerceAtLeast(0L).toDouble()
            var unitIndex = 0
            while (size >= 1024.0 && unitIndex < units.lastIndex) {
                size /= 1024.0
                unitIndex++
            }
            val number = if (unitIndex == 0) {
                size.toLong().toString()
            } else {
                String.format(Locale.getDefault(), "%.1f", size)
            }
            return "$number ${units[unitIndex]}"
        }
    }
}
