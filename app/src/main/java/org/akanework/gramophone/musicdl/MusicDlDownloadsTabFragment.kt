package org.akanework.gramophone.musicdl

import android.net.Uri
import android.os.Bundle
import android.os.Environment
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.widget.Toast
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.AudioFile
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.DeleteOutline
import androidx.compose.material.icons.filled.ErrorOutline
import androidx.compose.material.icons.filled.FolderOpen
import androidx.compose.material.icons.filled.Lyrics
import androidx.compose.material.icons.filled.MusicNote
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.ComposeView
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.ViewCompositionStrategy
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.media3.common.MediaItem
import androidx.media3.common.MediaMetadata
import coil3.compose.AsyncImage
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import org.akanework.gramophone.logic.setMediaItemsWithTitle
import org.akanework.gramophone.ui.GramophoneTheme
import org.akanework.gramophone.ui.MainActivity
import org.akanework.gramophone.ui.fragments.BaseFragment
import java.io.File
import java.util.Locale

class MusicDlDownloadsTabFragment : BaseFragment(null) {
    override fun onCreateView(
        inflater: LayoutInflater,
        container: ViewGroup?,
        savedInstanceState: Bundle?,
    ): View {
        MusicDlLocalStore.ensureInitialized(requireContext())
        return ComposeView(requireContext()).apply {
            setViewCompositionStrategy(ViewCompositionStrategy.DisposeOnViewTreeLifecycleDestroyed)
            setContent {
                GramophoneTheme(pureDark = false) {
                    DownloadsManagerScreen(activity = mainActivity)
                }
            }
        }
    }
}

private data class LocalSavedFile(
    val file: File,
    val title: String,
    val artist: String,
    val sizeBytes: Long,
    val modifiedAt: Long,
    val hasLrcFile: Boolean,
)

@Composable
private fun DownloadsManagerScreen(activity: MainActivity) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val tasks by MusicDlLocalStore.downloadTasks.collectAsState()
    var refreshTick by remember { mutableIntStateOf(0) }
    var localFiles by remember { mutableStateOf<List<LocalSavedFile>>(emptyList()) }
    var backfillingLyrics by remember { mutableStateOf(false) }

    val activeTasks = remember(tasks) {
        tasks.filter { it.status == DownloadTaskStatus.DOWNLOADING }
    }
    val failedTasks = remember(tasks) {
        tasks.filter { it.status == DownloadTaskStatus.FAILED }
    }
    val completedTasks = remember(tasks) {
        tasks.filter { it.status == DownloadTaskStatus.COMPLETED }
    }

    LaunchedEffect(refreshTick, completedTasks.size, activeTasks.size) {
        localFiles = withContext(Dispatchers.IO) {
            scanMusicDlDirectory()
        }
    }

    fun playLocalFiles(files: List<LocalSavedFile>, startIndex: Int) {
        val controller = activity.getPlayer()
        if (controller == null) {
            Toast.makeText(activity, "播放器服务尚未就绪", Toast.LENGTH_SHORT).show()
            return
        }
        if (files.isEmpty()) return
        val items = files.map { f ->
            MediaItem.Builder()
                .setMediaId("local_musicdl:${f.file.absolutePath}")
                .setUri(Uri.fromFile(f.file))
                .setMediaMetadata(
                    MediaMetadata.Builder()
                        .setTitle(f.title)
                        .setArtist(f.artist.ifBlank { "已下载" })
                        .setAlbumTitle("Music-DL 已下载")
                        .build()
                )
                .build()
        }
        controller.setMediaItemsWithTitle(items, startIndex.coerceIn(0, items.lastIndex), "已下载")
        controller.prepare()
        controller.play()
    }

    Column(modifier = Modifier.fillMaxSize()) {
        // Compact summary header
        Surface(tonalElevation = 1.dp, modifier = Modifier.fillMaxWidth()) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 14.dp, vertical = 8.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Icon(
                    imageVector = Icons.Filled.FolderOpen,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.primary,
                    modifier = Modifier.size(18.dp)
                )
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = "保存目录：Music/music-dl/",
                        style = MaterialTheme.typography.bodyMedium,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                    Text(
                        text = "下载中 ${activeTasks.size} · 本地已保存 ${localFiles.size} 首",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
                if (localFiles.isNotEmpty()) {
                    val missingLrcCount = localFiles.count { !it.hasLrcFile }
                    if (missingLrcCount > 0) {
                        TextButton(
                            enabled = !backfillingLyrics,
                            onClick = {
                                backfillingLyrics = true
                                scope.launch {
                                    val (ok, total) = MusicDlLocalStore.backfillLyricsForSavedFiles(context)
                                    backfillingLyrics = false
                                    refreshTick++
                                    Toast.makeText(
                                        context,
                                        if (total == 0) "所有歌曲均已有 .lrc 歌词" else "已补全 $ok / $total 首 .lrc 歌词文件",
                                        Toast.LENGTH_LONG
                                    ).show()
                                }
                            }
                        ) {
                            if (backfillingLyrics) {
                                CircularProgressIndicator(modifier = Modifier.size(14.dp), strokeWidth = 2.dp)
                            } else {
                                Icon(Icons.Filled.Lyrics, contentDescription = null, modifier = Modifier.size(16.dp))
                            }
                            Spacer(Modifier.width(4.dp))
                            Text("补全歌词($missingLrcCount)")
                        }
                    }
                    TextButton(onClick = { playLocalFiles(localFiles, 0) }) {
                        Icon(Icons.Filled.PlayArrow, contentDescription = null, modifier = Modifier.size(18.dp))
                        Spacer(Modifier.width(2.dp))
                        Text("全部播放")
                    }
                }
                IconButton(onClick = {
                    refreshTick++
                    activity.updateLibrary()
                    Toast.makeText(context, "已刷新下载列表与本地曲库", Toast.LENGTH_SHORT).show()
                }) {
                    Icon(Icons.Filled.Refresh, contentDescription = "刷新")
                }
            }
        }
        HorizontalDivider()

        if (activeTasks.isEmpty() && failedTasks.isEmpty() && localFiles.isEmpty() && completedTasks.isEmpty()) {
            Box(
                modifier = Modifier.fillMaxSize().padding(24.dp),
                contentAlignment = Alignment.Center
            ) {
                Column(
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Text("暂无下载任务", style = MaterialTheme.typography.titleMedium)
                    Text(
                        "在搜索页、推荐歌单或播放页点击下载图标，即可实时查看下载进度并保存到 Music/music-dl/。",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }
        } else {
            LazyColumn(modifier = Modifier.fillMaxSize()) {
                if (activeTasks.isNotEmpty()) {
                    item {
                        SectionHeader("正在下载 (${activeTasks.size})")
                    }
                    items(activeTasks, key = { "active_${it.song.uniqueKey}" }) { task ->
                        ActiveDownloadRow(task = task)
                        HorizontalDivider()
                    }
                }

                if (failedTasks.isNotEmpty()) {
                    item {
                        SectionHeader("下载失败 (${failedTasks.size})")
                    }
                    items(failedTasks, key = { "failed_${it.song.uniqueKey}" }) { task ->
                        FailedDownloadRow(
                            task = task,
                            onRetry = {
                                MusicDlPlaybackHelper.saveSongWithToast(
                                    activity,
                                    scope,
                                    task.song,
                                    task.quality
                                )
                            },
                            onRemove = {
                                MusicDlLocalStore.removeDownloadTask(context, task.song.uniqueKey)
                            }
                        )
                        HorizontalDivider()
                    }
                }

                if (localFiles.isNotEmpty()) {
                    item {
                        SectionHeader("已保存到本地 (${localFiles.size})")
                    }
                    itemsIndexed(localFiles, key = { _, f -> f.file.absolutePath }) { idx, item ->
                        LocalSavedFileRow(
                            item = item,
                            onPlay = { playLocalFiles(localFiles, idx) }
                        )
                        HorizontalDivider()
                    }
                } else if (completedTasks.isNotEmpty()) {
                    item {
                        SectionHeader("最近已下载 (${completedTasks.size})")
                    }
                    itemsIndexed(completedTasks, key = { _, t -> "done_${t.song.uniqueKey}" }) { idx, task ->
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clickable {
                                    MusicDlPlaybackHelper.playSongs(
                                        activity,
                                        completedTasks.map { it.song },
                                        idx,
                                        "已下载"
                                    )
                                }
                                .padding(horizontal = 14.dp, vertical = 10.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Icon(
                                Icons.Filled.CheckCircle,
                                contentDescription = null,
                                tint = MaterialTheme.colorScheme.primary,
                                modifier = Modifier.size(22.dp)
                            )
                            Spacer(Modifier.width(12.dp))
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = task.song.name,
                                    style = MaterialTheme.typography.bodyLarge,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                                Text(
                                    text = "${task.song.artist} · ${formatSize(task.downloadedBytes)} · ${MusicDlQualityOption.displayLabel(task.quality)}",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                            }
                        }
                        HorizontalDivider()
                    }
                }

                item { Spacer(Modifier.height(112.dp)) }
            }
        }
    }
}

@Composable
private fun SectionHeader(title: String) {
    Text(
        text = title,
        style = MaterialTheme.typography.labelLarge,
        color = MaterialTheme.colorScheme.primary,
        modifier = Modifier.padding(horizontal = 14.dp, vertical = 8.dp)
    )
}

@Composable
private fun ActiveDownloadRow(task: MusicDlDownloadTask) {
    val context = LocalContext.current
    val coverUrl = remember(task.song.cover, task.song.source) {
        MusicDlClient.resolveCoverUrl(context, task.song.cover, task.song.source)
    }

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 14.dp, vertical = 10.dp),
        verticalArrangement = Arrangement.spacedBy(6.dp)
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Box(
                modifier = Modifier
                    .size(42.dp)
                    .clip(RoundedCornerShape(8.dp))
                    .background(MaterialTheme.colorScheme.surfaceVariant),
                contentAlignment = Alignment.Center
            ) {
                Icon(
                    Icons.Filled.MusicNote,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.size(20.dp)
                )
                if (coverUrl.isNotBlank()) {
                    AsyncImage(
                        model = coverUrl,
                        contentDescription = task.song.name,
                        contentScale = ContentScale.Crop,
                        modifier = Modifier.matchParentSize()
                    )
                }
            }
            Spacer(Modifier.width(12.dp))
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = task.song.name,
                    style = MaterialTheme.typography.bodyLarge,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                val sizeInfo = if (task.totalBytes > 0L) {
                    "${formatSize(task.downloadedBytes)} / ${formatSize(task.totalBytes)} · ${task.progressPercent ?: 0}%"
                } else if (task.downloadedBytes > 0L) {
                    "已下载 ${formatSize(task.downloadedBytes)}"
                } else {
                    "正在向服务端请求音频流..."
                }
                Text(
                    text = "${task.song.artist} · ${MusicDlQualityOption.displayLabel(task.quality)} · $sizeInfo",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
        }
        val prog = task.progress
        if (prog != null) {
            LinearProgressIndicator(
                progress = { prog },
                modifier = Modifier.fillMaxWidth()
            )
        } else {
            LinearProgressIndicator(modifier = Modifier.fillMaxWidth())
        }
    }
}

@Composable
private fun FailedDownloadRow(
    task: MusicDlDownloadTask,
    onRetry: () -> Unit,
    onRemove: () -> Unit,
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 14.dp, vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Icon(
            Icons.Filled.ErrorOutline,
            contentDescription = null,
            tint = MaterialTheme.colorScheme.error,
            modifier = Modifier.size(22.dp)
        )
        Spacer(Modifier.width(12.dp))
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = "${task.song.name} - ${task.song.artist}",
                style = MaterialTheme.typography.bodyMedium,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
            Text(
                text = task.errorMessage.ifBlank { "下载失败" },
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.error,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }
        TextButton(onClick = onRetry) { Text("重试") }
        IconButton(onClick = onRemove) {
            Icon(Icons.Filled.DeleteOutline, contentDescription = "清除记录", modifier = Modifier.size(20.dp))
        }
    }
}

@Composable
private fun LocalSavedFileRow(
    item: LocalSavedFile,
    onPlay: () -> Unit,
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clickable(onClick = onPlay)
            .padding(horizontal = 14.dp, vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Box(
            modifier = Modifier
                .size(42.dp)
                .clip(RoundedCornerShape(8.dp))
                .background(MaterialTheme.colorScheme.secondaryContainer),
            contentAlignment = Alignment.Center
        ) {
            Icon(
                Icons.Filled.AudioFile,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.onSecondaryContainer,
                modifier = Modifier.size(22.dp)
            )
        }
        Spacer(Modifier.width(12.dp))
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = item.title,
                style = MaterialTheme.typography.bodyLarge,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
            Text(
                text = buildString {
                    if (item.artist.isNotBlank()) append(item.artist).append(" · ")
                    append(item.file.extension.uppercase(Locale.US))
                    append(" · ")
                    append(formatSize(item.sizeBytes))
                    append(if (item.hasLrcFile) " · 含 .lrc" else " · 仅内嵌歌词")
                },
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }
        Icon(
            Icons.Filled.CheckCircle,
            contentDescription = "已保存",
            tint = MaterialTheme.colorScheme.primary,
            modifier = Modifier.size(18.dp)
        )
    }
}

private fun scanMusicDlDirectory(): List<LocalSavedFile> {
    @Suppress("DEPRECATION")
    val dir = File(
        Environment.getExternalStoragePublicDirectory(Environment.DIRECTORY_MUSIC),
        "music-dl"
    )
    if (!dir.exists() || !dir.isDirectory) return emptyList()
    val audioExts = setOf("mp3", "flac", "m4a", "ogg", "wav", "aac", "opus")
    return dir.listFiles()
        .orEmpty()
        .filter { f ->
            f.isFile &&
                !f.name.startsWith(".") &&
                f.extension.lowercase(Locale.US) in audioExts &&
                f.length() > 0L
        }
        .sortedByDescending { it.lastModified() }
        .map { f ->
            val base = f.nameWithoutExtension
            val parts = base.split(" - ", limit = 2)
            val (artist, title) = if (parts.size == 2) {
                parts[0].trim() to parts[1].trim()
            } else {
                "" to base
            }
            LocalSavedFile(
                file = f,
                title = title,
                artist = artist,
                sizeBytes = f.length(),
                modifiedAt = f.lastModified(),
                hasLrcFile = MusicDlLocalStore.hasSidecarLrc(f),
            )
        }
}

private fun formatSize(bytes: Long): String {
    if (bytes <= 0L) return "0 B"
    val mb = bytes / (1024.0 * 1024.0)
    return if (mb >= 1.0) {
        String.format(Locale.US, "%.1f MB", mb)
    } else {
        String.format(Locale.US, "%.0f KB", bytes / 1024.0)
    }
}
