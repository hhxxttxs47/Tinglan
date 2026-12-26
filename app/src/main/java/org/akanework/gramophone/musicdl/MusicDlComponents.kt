package org.akanework.gramophone.musicdl

import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.PlaylistAdd
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.Download
import androidx.compose.material.icons.filled.Favorite
import androidx.compose.material.icons.filled.FavoriteBorder
import androidx.compose.material.icons.filled.FolderOpen
import androidx.compose.material.icons.filled.MusicNote
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Checkbox
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import coil3.compose.AsyncImage
import kotlinx.coroutines.launch

@Composable
fun MusicDlInsetDivider(startPaddingDp: Int = 72) {
    HorizontalDivider(
        modifier = Modifier.padding(start = startPaddingDp.dp, end = 16.dp),
        thickness = 0.5.dp,
        color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.45f)
    )
}

@Composable
fun MusicDlSongRow(
    song: MusicDlSong,
    isFavorite: Boolean,
    isSaved: Boolean,
    isDownloading: Boolean,
    onPlay: () -> Unit,
    onToggleFavorite: () -> Unit,
    onAddToPlaylist: () -> Unit,
    onSaveLocal: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val context = LocalContext.current
    val coverUrl = remember(song.cover, song.source) {
        MusicDlClient.resolveCoverUrl(context, song.cover, song.source)
    }
    val allTasks by MusicDlLocalStore.downloadTasks.collectAsState()
    val activeTask = remember(allTasks, song.uniqueKey) {
        allTasks.firstOrNull {
            it.song.uniqueKey == song.uniqueKey && it.status == DownloadTaskStatus.DOWNLOADING
        }
    }

    Row(
        modifier = modifier
            .fillMaxWidth()
            .clickable(onClick = onPlay)
            .padding(horizontal = 16.dp, vertical = 9.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Box(
            modifier = Modifier
                .size(46.dp)
                .clip(RoundedCornerShape(10.dp))
                .background(MaterialTheme.colorScheme.surfaceContainerHigh),
            contentAlignment = Alignment.Center
        ) {
            Icon(
                imageVector = Icons.Filled.MusicNote,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.65f),
                modifier = Modifier.size(20.dp)
            )
            if (coverUrl.isNotBlank()) {
                AsyncImage(
                    model = coverUrl,
                    contentDescription = song.name,
                    contentScale = ContentScale.Crop,
                    modifier = Modifier.matchParentSize()
                )
            }
        }

        Spacer(Modifier.width(12.dp))

        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = song.name.ifBlank { "未知歌曲" },
                style = MaterialTheme.typography.bodyLarge.copy(
                    fontSize = 15.sp,
                    fontWeight = FontWeight.Medium
                ),
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
            Spacer(Modifier.height(3.dp))
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                Surface(
                    shape = RoundedCornerShape(5.dp),
                    color = MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.65f)
                ) {
                    Text(
                        text = MusicDlClient.sourceDisplayName(song.source),
                        style = MaterialTheme.typography.labelSmall.copy(fontSize = 10.sp),
                        color = MaterialTheme.colorScheme.primary,
                        modifier = Modifier.padding(horizontal = 5.dp, vertical = 1.dp)
                    )
                }
                val sub = buildString {
                    append(song.artist.ifBlank { "未知歌手" })
                    if (song.album.isNotBlank()) append(" · ").append(song.album)
                    if (song.durationSec > 0) append(" · ").append(song.formattedDuration)
                }
                Text(
                    text = sub,
                    style = MaterialTheme.typography.bodySmall.copy(fontSize = 12.sp),
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
        }

        IconButton(onClick = onToggleFavorite, modifier = Modifier.size(36.dp)) {
            Icon(
                imageVector = if (isFavorite) Icons.Filled.Favorite else Icons.Filled.FavoriteBorder,
                contentDescription = if (isFavorite) "取消收藏" else "收藏",
                tint = if (isFavorite) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.78f),
                modifier = Modifier.size(19.dp)
            )
        }

        IconButton(onClick = onAddToPlaylist, modifier = Modifier.size(36.dp)) {
            Icon(
                imageVector = Icons.AutoMirrored.Filled.PlaylistAdd,
                contentDescription = "加入 music-dl 歌单",
                tint = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.78f),
                modifier = Modifier.size(19.dp)
            )
        }

        IconButton(
            onClick = onSaveLocal,
            enabled = !isDownloading,
            modifier = Modifier.size(36.dp)
        ) {
            when {
                isDownloading -> {
                    val prog = activeTask?.progress
                    Box(contentAlignment = Alignment.Center) {
                        if (prog != null) {
                            CircularProgressIndicator(
                                progress = { prog },
                                modifier = Modifier.size(22.dp),
                                strokeWidth = 2.dp
                            )
                            Text(
                                text = "${activeTask.progressPercent ?: 0}",
                                style = MaterialTheme.typography.labelSmall
                            )
                        } else {
                            CircularProgressIndicator(
                                modifier = Modifier.size(18.dp),
                                strokeWidth = 2.dp
                            )
                        }
                    }
                }
                isSaved -> {
                    Icon(
                        imageVector = Icons.Filled.CheckCircle,
                        contentDescription = "已保存到本地",
                        tint = MaterialTheme.colorScheme.primary,
                        modifier = Modifier.size(20.dp)
                    )
                }
                else -> {
                    Icon(
                        imageVector = Icons.Filled.Download,
                        contentDescription = "保存到本地",
                        tint = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.size(20.dp)
                    )
                }
            }
        }
    }
}

@Composable
fun AddToCollectionDialog(
    song: MusicDlSong,
    onDismiss: () -> Unit,
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var collections by remember { mutableStateOf<List<MusicDlCollection>>(emptyList()) }
    var loading by remember { mutableStateOf(true) }
    var errorMsg by remember { mutableStateOf<String?>(null) }
    var newName by remember { mutableStateOf("") }
    var busy by remember { mutableStateOf(false) }

    LaunchedEffect(song.uniqueKey) {
        loading = true
        errorMsg = null
        MusicDlClient.getCollections(context, includeImported = false)
            .onSuccess { collections = it }
            .onFailure { errorMsg = it.message ?: "加载歌单失败" }
        loading = false
    }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("收藏到 music-dl 歌单") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Text(
                    text = "${song.name} - ${song.artist}",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    OutlinedTextField(
                        value = newName,
                        onValueChange = { newName = it },
                        placeholder = { Text("新建歌单名") },
                        singleLine = true,
                        modifier = Modifier.weight(1f)
                    )
                    IconButton(
                        enabled = !busy && newName.isNotBlank(),
                        onClick = {
                            busy = true
                            scope.launch {
                                MusicDlClient.createCollection(context, newName)
                                    .onSuccess { newId ->
                                        MusicDlClient.addSongToCollection(context, newId, song)
                                            .onSuccess {
                                                Toast.makeText(context, "已新建并加入「$newName」", Toast.LENGTH_SHORT).show()
                                                onDismiss()
                                            }
                                            .onFailure {
                                                Toast.makeText(context, "加入失败：${it.message}", Toast.LENGTH_SHORT).show()
                                            }
                                    }
                                    .onFailure {
                                        Toast.makeText(context, "创建失败：${it.message}", Toast.LENGTH_SHORT).show()
                                    }
                                busy = false
                            }
                        }
                    ) {
                        Icon(Icons.Filled.Add, contentDescription = "新建并加入")
                    }
                }

                HorizontalDivider()

                when {
                    loading -> {
                        Box(modifier = Modifier.fillMaxWidth().padding(16.dp), contentAlignment = Alignment.Center) {
                            CircularProgressIndicator(modifier = Modifier.size(24.dp))
                        }
                    }
                    errorMsg != null -> {
                        Text(errorMsg!!, color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodySmall)
                    }
                    collections.isEmpty() -> {
                        Text(
                            "服务端暂无自建歌单，请在上方输入名称新建一个。",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                    else -> {
                        LazyColumn(modifier = Modifier.fillMaxWidth().height(200.dp)) {
                            items(collections, key = { it.id }) { col ->
                                Row(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .clickable(enabled = !busy) {
                                            busy = true
                                            scope.launch {
                                                MusicDlClient.addSongToCollection(context, col.id, song)
                                                    .onSuccess {
                                                        Toast.makeText(context, "已加入「${col.name}」", Toast.LENGTH_SHORT).show()
                                                        onDismiss()
                                                    }
                                                    .onFailure {
                                                        Toast.makeText(context, "加入失败：${it.message}", Toast.LENGTH_SHORT).show()
                                                    }
                                                busy = false
                                            }
                                        }
                                        .padding(vertical = 10.dp, horizontal = 4.dp),
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Text(
                                        text = col.name,
                                        style = MaterialTheme.typography.bodyMedium,
                                        modifier = Modifier.weight(1f),
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                }
                                HorizontalDivider()
                            }
                        }
                    }
                }
            }
        },
        confirmButton = {
            TextButton(onClick = onDismiss) { Text("关闭") }
        }
    )
}

@Composable
fun DownloadQualityDialog(
    song: MusicDlSong,
    onDismiss: () -> Unit,
    onSelectQuality: (quality: String) -> Unit,
) {
    val context = LocalContext.current
    var options by remember(song.source) { mutableStateOf(MusicDlQualityOption.DEFAULT_OPTIONS) }
    var loading by remember(song.source) { mutableStateOf(true) }
    var rememberAsDefault by remember { mutableStateOf(false) }
    val currentDefault = remember { MusicDlPrefs.getDownloadQuality(context) }

    LaunchedEffect(song.source) {
        loading = true
        options = MusicDlClient.getQualityOptionsForSource(context, song.source)
        loading = false
    }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("选择下载品质") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                Text(
                    text = "${song.name} - ${song.artist} (${song.source})",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                if (loading) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        modifier = Modifier.padding(vertical = 8.dp)
                    ) {
                        CircularProgressIndicator(modifier = Modifier.size(16.dp), strokeWidth = 2.dp)
                        Text("读取该音源支持品质...", style = MaterialTheme.typography.bodySmall)
                    }
                }
                LazyColumn(modifier = Modifier.fillMaxWidth().height(230.dp)) {
                    items(options, key = { it.value }) { opt ->
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clickable {
                                    if (rememberAsDefault) {
                                        MusicDlPrefs.setDownloadQuality(context, opt.value)
                                        MusicDlPrefs.setAskQualityOnSave(context, false)
                                    }
                                    onSelectQuality(opt.value)
                                }
                                .padding(vertical = 6.dp, horizontal = 4.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            RadioButton(
                                selected = opt.value.equals(currentDefault, ignoreCase = true),
                                onClick = {
                                    if (rememberAsDefault) {
                                        MusicDlPrefs.setDownloadQuality(context, opt.value)
                                        MusicDlPrefs.setAskQualityOnSave(context, false)
                                    }
                                    onSelectQuality(opt.value)
                                }
                            )
                            Spacer(Modifier.width(6.dp))
                            Column(modifier = Modifier.weight(1f)) {
                                Text(text = opt.label, style = MaterialTheme.typography.bodyMedium)
                                Text(
                                    text = opt.value,
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                        }
                        HorizontalDivider()
                    }
                }
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clickable { rememberAsDefault = !rememberAsDefault }
                        .padding(top = 4.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Checkbox(
                        checked = rememberAsDefault,
                        onCheckedChange = { rememberAsDefault = it }
                    )
                    Text(
                        text = "设为默认品质，下次点击直接下载",
                        style = MaterialTheme.typography.bodySmall
                    )
                }
            }
        },
        confirmButton = {
            TextButton(onClick = onDismiss) { Text("取消") }
        }
    )
}

@Composable
fun DownloadDirectoryDialog(
    onDismiss: () -> Unit,
    onChanged: () -> Unit = {},
) {
    val context = LocalContext.current
    var relativeInput by remember { mutableStateOf(MusicDlPrefs.getDownloadRelativeDir(context)) }
    val currentDisplay = remember(MusicDlPrefs.downloadDirVersion.collectAsState().value) {
        MusicDlPrefs.getDownloadDirDisplayPath(context)
    }
    val presets = remember {
        listOf(
            "Music/music-dl",
            "Music/听澜",
            "Download/Tinglan",
        )
    }

    val folderPicker = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenDocumentTree()
    ) { uri ->
        if (uri != null) {
            MusicDlPrefs.setDownloadTreeUri(context, uri)
            val label = MusicDlPrefs.getDownloadDirDisplayPath(context)
            Toast.makeText(context, "下载目录已设为：$label", Toast.LENGTH_SHORT).show()
            onChanged()
            onDismiss()
        }
    }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("自定义下载目录") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Text(
                    text = "当前目录：$currentDisplay",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.primary
                )

                Button(
                    onClick = {
                        runCatching {
                            folderPicker.launch(MusicDlPrefs.getDownloadTreeUri(context))
                        }.onFailure {
                            Toast.makeText(context, "当前设备不支持系统文件夹选择器，可使用下方路径设置", Toast.LENGTH_LONG).show()
                        }
                    },
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Icon(Icons.Filled.FolderOpen, contentDescription = null, modifier = Modifier.size(18.dp))
                    Spacer(Modifier.width(6.dp))
                    Text("从系统选择任意文件夹（推荐）")
                }

                HorizontalDivider()

                Text(
                    text = "或输入/选择快捷相对路径：",
                    style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )

                LazyRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    items(presets) { preset ->
                        FilterChip(
                            selected = relativeInput.equals(preset, ignoreCase = true) &&
                                MusicDlPrefs.getDownloadTreeUri(context) == null,
                            onClick = { relativeInput = preset },
                            label = { Text(preset) }
                        )
                    }
                }

                OutlinedTextField(
                    value = relativeInput,
                    onValueChange = { relativeInput = it },
                    label = { Text("相对目录（如 Music/听澜 或 Download/音乐）") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    OutlinedButton(
                        onClick = {
                            MusicDlPrefs.resetDownloadDir(context)
                            Toast.makeText(context, "已恢复默认目录：Music/music-dl/", Toast.LENGTH_SHORT).show()
                            onChanged()
                            onDismiss()
                        },
                        modifier = Modifier.weight(1f)
                    ) {
                        Text("恢复默认")
                    }
                    Button(
                        onClick = {
                            MusicDlPrefs.setDownloadRelativeDir(context, relativeInput)
                            val label = MusicDlPrefs.getDownloadDirDisplayPath(context)
                            Toast.makeText(context, "下载目录已设为：$label", Toast.LENGTH_SHORT).show()
                            onChanged()
                            onDismiss()
                        },
                        modifier = Modifier.weight(1f)
                    ) {
                        Text("应用路径")
                    }
                }
            }
        },
        confirmButton = {
            TextButton(onClick = onDismiss) { Text("关闭") }
        }
    )
}

@Composable
fun SiteSwitcherDialog(
    onDismiss: () -> Unit,
    onManageSites: () -> Unit,
) {
    val context = LocalContext.current
    val siteVersion by MusicDlPrefs.activeSiteVersion.collectAsState()
    val sites = remember(siteVersion) { MusicDlPrefs.getSites(context) }
    val activeId = remember(siteVersion) { MusicDlPrefs.getActiveSiteId(context) }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("切换 Music-DL 站点") },
        text = {
            if (sites.isEmpty()) {
                Text(
                    text = "还没有保存任何站点，请先前往设置添加。",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            } else {
                LazyColumn(modifier = Modifier.fillMaxWidth().height((sites.size.coerceAtMost(5) * 64).dp)) {
                    items(sites, key = { it.id }) { site ->
                        val selected = site.id == activeId
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clickable {
                                    MusicDlPrefs.setActiveSite(context, site.id)
                                    Toast.makeText(context, "已切换到：${site.displayName}", Toast.LENGTH_SHORT).show()
                                    onDismiss()
                                }
                                .padding(vertical = 8.dp, horizontal = 4.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            RadioButton(
                                selected = selected,
                                onClick = {
                                    MusicDlPrefs.setActiveSite(context, site.id)
                                    Toast.makeText(context, "已切换到：${site.displayName}", Toast.LENGTH_SHORT).show()
                                    onDismiss()
                                }
                            )
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = site.displayName,
                                    style = MaterialTheme.typography.bodyMedium,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                                Text(
                                    text = MusicDlPrefs.normalizeServerUrl(site.baseUrl),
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
            }
        },
        dismissButton = {
            TextButton(onClick = {
                onDismiss()
                onManageSites()
            }) {
                Text("管理/添加站点")
            }
        },
        confirmButton = {
            TextButton(onClick = onDismiss) { Text("关闭") }
        }
    )
}
