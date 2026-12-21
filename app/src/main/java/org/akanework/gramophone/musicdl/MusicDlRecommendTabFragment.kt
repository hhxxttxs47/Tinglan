package org.akanework.gramophone.musicdl

import android.content.Intent
import android.os.Bundle
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.widget.Toast
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.CloudDownload
import androidx.compose.material.icons.filled.LibraryAdd
import androidx.compose.material.icons.filled.LibraryMusic
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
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
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.ComposeView
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.ViewCompositionStrategy
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import coil3.compose.AsyncImage
import kotlinx.coroutines.launch
import org.akanework.gramophone.ui.GramophoneTheme
import org.akanework.gramophone.ui.MainActivity
import org.akanework.gramophone.ui.fragments.BaseFragment

class MusicDlRecommendTabFragment : BaseFragment(null) {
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
                    HomeRecommendPlaylistsScreen(
                        activity = mainActivity,
                        onOpenSettings = {
                            startActivity(Intent(requireContext(), MusicDlSettingsActivity::class.java))
                        },
                        onOpenHub = {
                            mainActivity.startFragment(MusicDlHubFragment())
                        }
                    )
                }
            }
        }
    }
}

private data class HomeOpenedPlaylist(
    val title: String,
    val subtitle: String,
    val songs: List<MusicDlSong>,
    val importCard: MusicDlPlaylistCard? = null,
)

@Composable
private fun HomeRecommendPlaylistsScreen(
    activity: MainActivity,
    onOpenSettings: () -> Unit,
    onOpenHub: () -> Unit,
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val favorites by MusicDlLocalStore.favorites.collectAsState()
    val savedTracks by MusicDlLocalStore.savedTracks.collectAsState()
    val downloadingKeys by MusicDlLocalStore.downloadingKeys.collectAsState()
    val favKeys = remember(favorites) { favorites.map { it.uniqueKey }.toSet() }

    // 0 = 每日推荐, 1 = 服务端歌单, 2 = 账号歌单
    var mode by remember { mutableIntStateOf(0) }
    var loading by remember { mutableStateOf(false) }
    var errorMsg by remember { mutableStateOf<String?>(null) }
    var playlistCards by remember { mutableStateOf<List<MusicDlPlaylistCard>>(emptyList()) }
    var serverCollections by remember { mutableStateOf<List<MusicDlCollection>>(emptyList()) }
    var openedPlaylist by remember { mutableStateOf<HomeOpenedPlaylist?>(null) }
    var openingDetail by remember { mutableStateOf(false) }
    var songForPlaylist by remember { mutableStateOf<MusicDlSong?>(null) }
    var songForQuality by remember { mutableStateOf<MusicDlSong?>(null) }

    fun loadData(targetMode: Int) {
        if (!MusicDlPrefs.isConfigured(context)) return
        loading = true
        errorMsg = null
        scope.launch {
            when (targetMode) {
                0 -> {
                    MusicDlClient.getRecommendPlaylists(context)
                        .onSuccess { playlistCards = it }
                        .onFailure { errorMsg = it.message ?: "加载推荐歌单失败" }
                }
                1 -> {
                    MusicDlClient.getCollections(context, includeImported = true)
                        .onSuccess { serverCollections = it }
                        .onFailure { errorMsg = it.message ?: "加载服务端歌单失败" }
                }
                2 -> {
                    MusicDlClient.getUserPlaylists(context)
                        .onSuccess { playlistCards = it }
                        .onFailure { errorMsg = it.message ?: "加载账号歌单失败" }
                }
            }
            loading = false
        }
    }

    LaunchedEffect(mode) {
        loadData(mode)
    }

    fun requestSave(song: MusicDlSong) {
        if (MusicDlPrefs.isAskQualityOnSave(context)) {
            songForQuality = song
        } else {
            MusicDlPlaybackHelper.saveSongWithToast(
                activity,
                scope,
                song,
                MusicDlPrefs.getDownloadQuality(context)
            )
        }
    }

    Box(modifier = Modifier.fillMaxSize()) {
        val detail = openedPlaylist
        if (detail != null) {
            Column(modifier = Modifier.fillMaxSize()) {
                Surface(tonalElevation = 1.dp, modifier = Modifier.fillMaxWidth()) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 6.dp, vertical = 6.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(4.dp)
                    ) {
                        IconButton(onClick = { openedPlaylist = null }) {
                            Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "返回推荐歌单")
                        }
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = detail.title,
                                style = MaterialTheme.typography.titleSmall,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                            Text(
                                text = detail.subtitle,
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                        detail.importCard?.let { card ->
                            IconButton(onClick = {
                                scope.launch {
                                    MusicDlClient.importCollection(context, card)
                                        .onSuccess {
                                            Toast.makeText(context, "已导入到服务端歌单", Toast.LENGTH_SHORT).show()
                                        }
                                        .onFailure {
                                            Toast.makeText(context, "导入失败：${it.message}", Toast.LENGTH_SHORT).show()
                                        }
                                }
                            }) {
                                Icon(Icons.Filled.LibraryAdd, contentDescription = "导入服务端")
                            }
                        }
                        IconButton(
                            enabled = detail.songs.isNotEmpty(),
                            onClick = {
                                val quality = MusicDlPrefs.getDownloadQuality(context)
                                val missing = detail.songs.filterNot { savedTracks.containsKey(it.uniqueKey) }
                                if (missing.isEmpty()) {
                                    Toast.makeText(context, "歌单曲目均已保存到本地", Toast.LENGTH_SHORT).show()
                                } else {
                                    Toast.makeText(context, "已加入队列：保存 ${missing.size} 首到本地（可在「下载」查看进度）", Toast.LENGTH_SHORT).show()
                                    scope.launch {
                                        var ok = 0
                                        for (s in missing) {
                                            if (MusicDlLocalStore.saveSongToLocal(context, s, quality) {
                                                    activity.updateLibrary()
                                                }.isSuccess) ok++
                                        }
                                        Toast.makeText(context, "整单保存完成：$ok / ${missing.size} 首", Toast.LENGTH_LONG).show()
                                    }
                                }
                            }
                        ) {
                            Icon(Icons.Filled.CloudDownload, contentDescription = "整单存本地")
                        }
                        FilledTonalButton(
                            onClick = { MusicDlPlaybackHelper.playSongs(activity, detail.songs, 0, detail.title) },
                            enabled = detail.songs.isNotEmpty(),
                            contentPadding = PaddingValues(horizontal = 12.dp, vertical = 6.dp)
                        ) {
                            Icon(Icons.Filled.PlayArrow, contentDescription = null, modifier = Modifier.size(18.dp))
                            Spacer(Modifier.width(2.dp))
                            Text("播放")
                        }
                    }
                }
                HorizontalDivider()
                LazyColumn(modifier = Modifier.fillMaxSize()) {
                    itemsIndexed(detail.songs, key = { idx, s -> "${s.uniqueKey}_$idx" }) { idx, song ->
                        MusicDlSongRow(
                            song = song,
                            isFavorite = favKeys.contains(song.uniqueKey),
                            isSaved = savedTracks.containsKey(song.uniqueKey),
                            isDownloading = downloadingKeys.contains(song.uniqueKey),
                            onPlay = { MusicDlPlaybackHelper.playSongs(activity, detail.songs, idx, detail.title) },
                            onToggleFavorite = {
                                val nowFav = MusicDlLocalStore.toggleFavorite(context, song)
                                Toast.makeText(
                                    context,
                                    if (nowFav) "已收藏：${song.name}" else "已取消收藏：${song.name}",
                                    Toast.LENGTH_SHORT
                                ).show()
                            },
                            onAddToPlaylist = { songForPlaylist = song },
                            onSaveLocal = { requestSave(song) },
                        )
                        HorizontalDivider()
                    }
                    item { Spacer(Modifier.height(112.dp)) }
                }
            }
        } else {
            Column(modifier = Modifier.fillMaxSize()) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 12.dp, vertical = 8.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    FilterChip(
                        selected = mode == 0,
                        onClick = { mode = 0 },
                        label = { Text("每日推荐") }
                    )
                    FilterChip(
                        selected = mode == 1,
                        onClick = { mode = 1 },
                        label = { Text("服务端歌单") }
                    )
                    FilterChip(
                        selected = mode == 2,
                        onClick = { mode = 2 },
                        label = { Text("账号歌单") }
                    )
                    Spacer(Modifier.weight(1f))
                    TextButton(onClick = onOpenHub) {
                        Text("收藏(${favorites.size})")
                    }
                    IconButton(onClick = { loadData(mode) }, enabled = !loading) {
                        Icon(Icons.Filled.Refresh, contentDescription = "刷新推荐歌单")
                    }
                }
                HorizontalDivider()

                when {
                    loading -> {
                        Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                            Column(
                                horizontalAlignment = Alignment.CenterHorizontally,
                                verticalArrangement = Arrangement.spacedBy(10.dp)
                            ) {
                                CircularProgressIndicator()
                                Text("正在从 music-dl 加载歌单...", style = MaterialTheme.typography.bodyMedium)
                            }
                        }
                    }
                    errorMsg != null -> {
                        Box(modifier = Modifier.fillMaxSize().padding(24.dp), contentAlignment = Alignment.Center) {
                            Column(
                                horizontalAlignment = Alignment.CenterHorizontally,
                                verticalArrangement = Arrangement.spacedBy(10.dp)
                            ) {
                                Text(errorMsg!!, color = MaterialTheme.colorScheme.error)
                                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                    Button(onClick = { loadData(mode) }) { Text("重试") }
                                    OutlinedButton(onClick = onOpenSettings) {
                                        Icon(Icons.Filled.Settings, contentDescription = null, modifier = Modifier.size(16.dp))
                                        Spacer(Modifier.width(4.dp))
                                        Text("登录/服务设置")
                                    }
                                }
                            }
                        }
                    }
                    mode == 1 -> {
                        if (serverCollections.isEmpty()) {
                            Box(modifier = Modifier.fillMaxSize().padding(24.dp), contentAlignment = Alignment.Center) {
                                Text("服务端暂无歌单", color = MaterialTheme.colorScheme.onSurfaceVariant)
                            }
                        } else {
                            LazyVerticalGrid(
                                columns = GridCells.Adaptive(minSize = 156.dp),
                                contentPadding = PaddingValues(start = 12.dp, end = 12.dp, top = 12.dp, bottom = 112.dp),
                                horizontalArrangement = Arrangement.spacedBy(12.dp),
                                verticalArrangement = Arrangement.spacedBy(12.dp),
                                modifier = Modifier.fillMaxSize()
                            ) {
                                items(serverCollections, key = { it.id }) { col ->
                                    RecommendPlaylistGridCard(
                                        name = col.name,
                                        badge = if (col.isImported) col.source else "自建",
                                        subtitle = if (col.trackCount > 0) "${col.trackCount} 首" else col.creator.ifBlank { "服务端歌单" },
                                        coverUrl = MusicDlClient.resolveCoverUrl(context, col.cover, col.source),
                                        onClick = {
                                            openingDetail = true
                                            scope.launch {
                                                MusicDlClient.getCollectionSongs(context, col.id)
                                                    .onSuccess { songs ->
                                                        openedPlaylist = HomeOpenedPlaylist(
                                                            title = col.name,
                                                            subtitle = "共 ${songs.size} 首",
                                                            songs = songs
                                                        )
                                                    }
                                                    .onFailure {
                                                        Toast.makeText(context, "打开失败：${it.message}", Toast.LENGTH_LONG).show()
                                                    }
                                                openingDetail = false
                                            }
                                        }
                                    )
                                }
                            }
                        }
                    }
                    playlistCards.isEmpty() -> {
                        Box(modifier = Modifier.fillMaxSize().padding(24.dp), contentAlignment = Alignment.Center) {
                            Text("暂无推荐歌单，请先在设置中登录 music-dl", color = MaterialTheme.colorScheme.onSurfaceVariant)
                        }
                    }
                    else -> {
                        LazyVerticalGrid(
                            columns = GridCells.Adaptive(minSize = 156.dp),
                            contentPadding = PaddingValues(start = 12.dp, end = 12.dp, top = 12.dp, bottom = 112.dp),
                            horizontalArrangement = Arrangement.spacedBy(12.dp),
                            verticalArrangement = Arrangement.spacedBy(12.dp),
                            modifier = Modifier.fillMaxSize()
                        ) {
                            items(playlistCards, key = { "${it.source}:${it.id}" }) { card ->
                                RecommendPlaylistGridCard(
                                    name = card.name,
                                    badge = card.source,
                                    subtitle = buildString {
                                        if (card.creator.isNotBlank()) append(card.creator)
                                        if (card.trackCount > 0) {
                                            if (isNotEmpty()) append(" · ")
                                            append("${card.trackCount}首")
                                        }
                                    }.ifBlank { "点击查看曲目" },
                                    coverUrl = MusicDlClient.resolveCoverUrl(context, card.cover, card.source),
                                    onClick = {
                                        openingDetail = true
                                        scope.launch {
                                            MusicDlClient.getPlaylistSongs(context, card)
                                                .onSuccess { songs ->
                                                    openedPlaylist = HomeOpenedPlaylist(
                                                        title = card.name,
                                                        subtitle = "${card.source} · 共 ${songs.size} 首",
                                                        songs = songs,
                                                        importCard = card
                                                    )
                                                }
                                                .onFailure {
                                                    Toast.makeText(context, "打开失败：${it.message}", Toast.LENGTH_LONG).show()
                                                }
                                            openingDetail = false
                                        }
                                    }
                                )
                            }
                        }
                    }
                }
            }
        }

        if (openingDetail) {
            Surface(
                color = MaterialTheme.colorScheme.scrim.copy(alpha = 0.35f),
                modifier = Modifier.fillMaxSize()
            ) {
                Box(contentAlignment = Alignment.Center) {
                    CircularProgressIndicator()
                }
            }
        }
    }

    songForPlaylist?.let { target ->
        AddToCollectionDialog(song = target, onDismiss = { songForPlaylist = null })
    }

    songForQuality?.let { target ->
        DownloadQualityDialog(
            song = target,
            onDismiss = { songForQuality = null },
            onSelectQuality = { quality ->
                songForQuality = null
                MusicDlPlaybackHelper.saveSongWithToast(activity, scope, target, quality)
            }
        )
    }
}

@Composable
private fun RecommendPlaylistGridCard(
    name: String,
    badge: String,
    subtitle: String,
    coverUrl: String,
    onClick: () -> Unit,
) {
    Card(
        shape = RoundedCornerShape(14.dp),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainerLow),
        modifier = Modifier
            .fillMaxWidth()
            .clickable(onClick = onClick)
    ) {
        Column {
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .aspectRatio(1f)
                    .background(MaterialTheme.colorScheme.surfaceVariant),
                contentAlignment = Alignment.Center
            ) {
                Icon(
                    imageVector = Icons.Filled.LibraryMusic,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.size(36.dp)
                )
                if (coverUrl.isNotBlank()) {
                    AsyncImage(
                        model = coverUrl,
                        contentDescription = name,
                        contentScale = ContentScale.Crop,
                        modifier = Modifier.matchParentSize()
                    )
                }
                if (badge.isNotBlank()) {
                    Surface(
                        shape = RoundedCornerShape(6.dp),
                        color = MaterialTheme.colorScheme.secondaryContainer.copy(alpha = 0.92f),
                        modifier = Modifier
                            .align(Alignment.TopEnd)
                            .padding(6.dp)
                    ) {
                        Text(
                            text = badge,
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSecondaryContainer,
                            modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp)
                        )
                    }
                }
            }
            Column(modifier = Modifier.padding(10.dp)) {
                Text(
                    text = name,
                    style = MaterialTheme.typography.bodyMedium,
                    maxLines = 2,
                    minLines = 2,
                    overflow = TextOverflow.Ellipsis
                )
                Spacer(Modifier.height(3.dp))
                Text(
                    text = subtitle,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
        }
    }
}
