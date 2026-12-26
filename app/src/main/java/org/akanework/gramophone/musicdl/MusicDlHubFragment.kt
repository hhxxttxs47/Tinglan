package org.akanework.gramophone.musicdl

import android.content.Intent
import android.os.Bundle
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.widget.Toast
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.CloudDownload
import androidx.compose.material.icons.filled.Dns
import androidx.compose.material.icons.filled.Download
import androidx.compose.material.icons.filled.LibraryMusic
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.PrimaryTabRow
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Tab
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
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
import coil3.compose.AsyncImage
import kotlinx.coroutines.launch
import org.akanework.gramophone.ui.GramophoneTheme
import org.akanework.gramophone.ui.MainActivity
import org.akanework.gramophone.ui.fragments.BaseFragment

class MusicDlHubFragment : BaseFragment(true) {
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
                    MusicDlHubScreen(
                        activity = mainActivity,
                        onBack = { requireActivity().supportFragmentManager.popBackStack() },
                        onOpenSettings = {
                            startActivity(Intent(requireContext(), MusicDlSettingsActivity::class.java))
                        }
                    )
                }
            }
        }
    }
}

private data class OpenedPlaylistState(
    val title: String,
    val subtitle: String,
    val songs: List<MusicDlSong>,
    val canImport: MusicDlPlaylistCard? = null,
)

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun MusicDlHubScreen(
    activity: MainActivity,
    onBack: () -> Unit,
    onOpenSettings: () -> Unit,
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val favorites by MusicDlLocalStore.favorites.collectAsState()
    val savedTracks by MusicDlLocalStore.savedTracks.collectAsState()
    val downloadingKeys by MusicDlLocalStore.downloadingKeys.collectAsState()
    val playerExpanded by activity.playerBottomSheet.isExpandedState.collectAsState()
    val siteVersion by MusicDlPrefs.activeSiteVersion.collectAsState()
    val savedSites = remember(siteVersion) { MusicDlPrefs.getSites(context) }
    val activeSiteName = remember(siteVersion) { MusicDlPrefs.getActiveSiteDisplayName(context) }
    val favKeys = remember(favorites) { favorites.map { it.uniqueKey }.toSet() }

    var selectedTab by remember { mutableIntStateOf(0) }
    var openedPlaylist by remember { mutableStateOf<OpenedPlaylistState?>(null) }
    var openingDetail by remember { mutableStateOf(false) }
    var songForPlaylist by remember { mutableStateOf<MusicDlSong?>(null) }
    var songForQuality by remember { mutableStateOf<MusicDlSong?>(null) }
    var showCreateDialog by remember { mutableStateOf(false) }
    var showSiteSwitcher by remember { mutableStateOf(false) }

    BackHandler(enabled = openedPlaylist != null && !playerExpanded) {
        openedPlaylist = null
    }

    // Tab 1: Server Collections
    var collections by remember { mutableStateOf<List<MusicDlCollection>>(emptyList()) }
    var collectionsLoading by remember { mutableStateOf(false) }
    var collectionsError by remember { mutableStateOf<String?>(null) }

    // Tab 2: Discover (Recommend + User Playlists)
    var discoverSourceTabs by remember { mutableStateOf<List<MusicDlPlaylistSourceTab>>(emptyList()) }
    var discoverSelectedSource by remember { mutableStateOf("all") }
    var discoverMode by remember { mutableIntStateOf(0) } // 0=recommend, 1=user_playlists
    var discoverLoading by remember { mutableStateOf(false) }
    var discoverError by remember { mutableStateOf<String?>(null) }

    // Tab 3: Search Playlists / Parse Share Link
    var searchInput by remember { mutableStateOf("") }
    var searchPlaylistResults by remember { mutableStateOf<List<MusicDlPlaylistCard>>(emptyList()) }
    var parsedLinkSongs by remember { mutableStateOf<List<MusicDlSong>>(emptyList()) }
    var searchLoading by remember { mutableStateOf(false) }
    var searchError by remember { mutableStateOf<String?>(null) }

    val configured = remember(siteVersion) { MusicDlPrefs.isConfigured(context) }

    fun requestSaveSong(song: MusicDlSong) {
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

    fun loadCollections() {
        if (!MusicDlPrefs.isConfigured(context)) return
        collectionsLoading = true
        collectionsError = null
        scope.launch {
            MusicDlClient.getCollections(context, includeImported = true)
                .onSuccess { collections = it }
                .onFailure { collectionsError = it.message ?: "加载服务端歌单失败" }
            collectionsLoading = false
        }
    }

    fun loadDiscover(mode: Int) {
        if (!MusicDlPrefs.isConfigured(context)) return
        discoverLoading = true
        discoverError = null
        scope.launch {
            val res = if (mode == 0) {
                MusicDlClient.getRecommendPlaylistTabs(context)
            } else {
                MusicDlClient.getUserPlaylistTabs(context)
            }
            res.onSuccess { tabs ->
                discoverSourceTabs = tabs
                if (discoverSelectedSource != "all" && tabs.none { it.source == discoverSelectedSource }) {
                    discoverSelectedSource = "all"
                }
            }.onFailure { discoverError = it.message ?: "加载推荐歌单失败" }
            discoverLoading = false
        }
    }

    LaunchedEffect(siteVersion) {
        openedPlaylist = null
        collections = emptyList()
        discoverSourceTabs = emptyList()
        discoverSelectedSource = "all"
    }

    LaunchedEffect(selectedTab, configured, siteVersion) {
        if (!configured) return@LaunchedEffect
        if (selectedTab == 1 && collections.isEmpty() && !collectionsLoading) {
            loadCollections()
        } else if (selectedTab == 2 && discoverSourceTabs.isEmpty() && !discoverLoading) {
            loadDiscover(discoverMode)
        }
    }

    Scaffold(
        topBar = {
            TopAppBar(
                title = {
                    val baseTitle = if (savedSites.size > 1) "歌单与收藏 · $activeSiteName" else "Music-DL 歌单与收藏"
                    Text(
                        text = openedPlaylist?.title ?: baseTitle,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                },
                navigationIcon = {
                    IconButton(onClick = {
                        if (openedPlaylist != null) openedPlaylist = null else onBack()
                    }) {
                        Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "返回")
                    }
                },
                actions = {
                    if (openedPlaylist == null && savedSites.size > 1) {
                        IconButton(onClick = { showSiteSwitcher = true }) {
                            Icon(Icons.Filled.Dns, contentDescription = "切换站点")
                        }
                    }
                    if (openedPlaylist == null && selectedTab == 1 && configured) {
                        IconButton(onClick = { showCreateDialog = true }) {
                            Icon(Icons.Filled.Add, contentDescription = "新建服务端歌单")
                        }
                        IconButton(onClick = { loadCollections() }) {
                            Icon(Icons.Filled.Refresh, contentDescription = "刷新")
                        }
                    }
                    IconButton(onClick = onOpenSettings) {
                        Icon(Icons.Filled.Settings, contentDescription = "Music-DL 设置")
                    }
                }
            )
        }
    ) { padding ->
        Box(
            modifier = Modifier
                .fillMaxSize()
                .padding(padding)
        ) {
            val detail = openedPlaylist
            if (detail != null) {
                PlaylistSongsDetailView(
                    detail = detail,
                    favKeys = favKeys,
                    savedTracks = savedTracks,
                    downloadingKeys = downloadingKeys,
                    onPlayAll = { idx ->
                        MusicDlPlaybackHelper.playSongs(activity, detail.songs, idx, detail.title)
                    },
                    onToggleFavorite = { song ->
                        val nowFav = MusicDlLocalStore.toggleFavorite(context, song)
                        Toast.makeText(
                            context,
                            if (nowFav) "已收藏：${song.name}" else "已取消收藏：${song.name}",
                            Toast.LENGTH_SHORT
                        ).show()
                    },
                    onAddToPlaylist = { song -> songForPlaylist = song },
                    onSaveSong = { song -> requestSaveSong(song) },
                    onSaveAll = {
                        val toDownload = detail.songs.filterNot { savedTracks.containsKey(it.uniqueKey) }
                        if (toDownload.isEmpty()) {
                            Toast.makeText(context, "歌单曲目均已保存到本地", Toast.LENGTH_SHORT).show()
                        } else {
                            Toast.makeText(context, "开始依次保存 ${toDownload.size} 首歌曲到本地", Toast.LENGTH_SHORT).show()
                            scope.launch {
                                var ok = 0
                                for (s in toDownload) {
                                    val r = MusicDlLocalStore.saveSongToLocal(context, s) {
                                        activity.updateLibrary()
                                    }
                                    if (r.isSuccess) ok++
                                }
                                Toast.makeText(context, "批量保存完成：$ok / ${toDownload.size} 首", Toast.LENGTH_LONG).show()
                            }
                        }
                    },
                    onImport = detail.canImport?.let { card ->
                        {
                            scope.launch {
                                MusicDlClient.importCollection(context, card)
                                    .onSuccess {
                                        Toast.makeText(context, "已导入到服务端歌单「${card.name}」", Toast.LENGTH_SHORT).show()
                                        loadCollections()
                                    }
                                    .onFailure {
                                        Toast.makeText(context, "导入失败：${it.message}", Toast.LENGTH_SHORT).show()
                                    }
                            }
                        }
                    }
                )
            } else {
                Column(modifier = Modifier.fillMaxSize()) {
                    PrimaryTabRow(selectedTabIndex = selectedTab) {
                        Tab(
                            selected = selectedTab == 0,
                            onClick = { selectedTab = 0 },
                            text = { Text("收藏(${favorites.size})") }
                        )
                        Tab(
                            selected = selectedTab == 1,
                            onClick = { selectedTab = 1 },
                            text = { Text("服务端歌单") }
                        )
                        Tab(
                            selected = selectedTab == 2,
                            onClick = { selectedTab = 2 },
                            text = { Text("推荐/账号") }
                        )
                        Tab(
                            selected = selectedTab == 3,
                            onClick = { selectedTab = 3 },
                            text = { Text("搜歌单/链接") }
                        )
                    }

                    when (selectedTab) {
                        0 -> {
                            // Local + Online Favorites
                            if (favorites.isEmpty()) {
                                EmptyHintView(
                                    title = "还没有收藏歌曲",
                                    subtitle = "在搜索页、歌单详情或播放页点击心形按钮即可收藏，随时一键播放或保存到本地。"
                                )
                            } else {
                                Column(modifier = Modifier.fillMaxSize()) {
                                    Row(
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .padding(horizontal = 16.dp, vertical = 8.dp),
                                        horizontalArrangement = Arrangement.spacedBy(10.dp),
                                        verticalAlignment = Alignment.CenterVertically
                                    ) {
                                        Button(
                                            onClick = {
                                                MusicDlPlaybackHelper.playSongs(activity, favorites, 0, "Music-DL 收藏")
                                            }
                                        ) {
                                            Icon(Icons.Filled.PlayArrow, contentDescription = null)
                                            Spacer(Modifier.width(4.dp))
                                            Text("播放全部")
                                        }
                                        OutlinedButton(
                                            onClick = {
                                                val missing = favorites.filterNot { savedTracks.containsKey(it.uniqueKey) }
                                                if (missing.isEmpty()) {
                                                    Toast.makeText(context, "收藏歌曲均已保存到本地", Toast.LENGTH_SHORT).show()
                                                } else {
                                                    Toast.makeText(context, "开始保存 ${missing.size} 首收藏歌曲", Toast.LENGTH_SHORT).show()
                                                    scope.launch {
                                                        var ok = 0
                                                        for (s in missing) {
                                                            if (MusicDlLocalStore.saveSongToLocal(context, s) {
                                                                    activity.updateLibrary()
                                                                }.isSuccess) ok++
                                                        }
                                                        Toast.makeText(context, "保存完成：$ok / ${missing.size} 首", Toast.LENGTH_LONG).show()
                                                    }
                                                }
                                            }
                                        ) {
                                            Icon(Icons.Filled.Download, contentDescription = null, modifier = Modifier.size(18.dp))
                                            Spacer(Modifier.width(4.dp))
                                            Text("全部保存到本地")
                                        }
                                    }
                                    HorizontalDivider()
                                    LazyColumn(modifier = Modifier.fillMaxSize()) {
                                        itemsIndexed(favorites, key = { _, s -> s.uniqueKey }) { idx, song ->
                                            MusicDlSongRow(
                                                song = song,
                                                isFavorite = true,
                                                isSaved = savedTracks.containsKey(song.uniqueKey),
                                                isDownloading = downloadingKeys.contains(song.uniqueKey),
                                                onPlay = { MusicDlPlaybackHelper.playSongs(activity, favorites, idx, "Music-DL 收藏") },
                                                onToggleFavorite = {
                                                    MusicDlLocalStore.toggleFavorite(context, song)
                                                    Toast.makeText(context, "已取消收藏：${song.name}", Toast.LENGTH_SHORT).show()
                                                },
                                                onAddToPlaylist = { songForPlaylist = song },
                                                onSaveLocal = { requestSaveSong(song) }
                                            )
                                            HorizontalDivider()
                                        }
                                        item { Spacer(Modifier.height(96.dp)) }
                                    }
                                }
                            }
                        }

                        1 -> {
                            // Server Collections
                            if (!configured) {
                                NotConfiguredView(onOpenSettings)
                            } else if (collectionsLoading) {
                                LoadingView("正在加载服务端歌单...")
                            } else if (collectionsError != null) {
                                ErrorRetryView(collectionsError!!, onRetry = { loadCollections() }, onOpenSettings = onOpenSettings)
                            } else if (collections.isEmpty()) {
                                EmptyHintView(
                                    title = "服务端暂无歌单",
                                    subtitle = "点击右上角 + 可在 music-dl 服务器新建歌单，或在「推荐/搜歌单」里导入外部歌单。"
                                )
                            } else {
                                LazyColumn(modifier = Modifier.fillMaxSize()) {
                                    items(collections, key = { it.id }) { col ->
                                        CollectionCardRow(
                                            name = col.name,
                                            subtitle = buildString {
                                                append(if (col.isImported) "外部导入 (${col.source})" else "自建歌单")
                                                if (col.trackCount > 0) append(" · ${col.trackCount} 首")
                                                if (col.creator.isNotBlank()) append(" · ${col.creator}")
                                            },
                                            cover = MusicDlClient.resolveCoverUrl(context, col.cover, col.source),
                                            onClick = {
                                                openingDetail = true
                                                scope.launch {
                                                    MusicDlClient.getCollectionSongs(context, col.id)
                                                        .onSuccess { songs ->
                                                            openedPlaylist = OpenedPlaylistState(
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
                                        HorizontalDivider()
                                    }
                                    item { Spacer(Modifier.height(96.dp)) }
                                }
                            }
                        }

                        2 -> {
                            // Recommend & Platform User Playlists
                            if (!configured) {
                                NotConfiguredView(onOpenSettings)
                            } else {
                                Column(modifier = Modifier.fillMaxSize()) {
                                    Row(
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .padding(horizontal = 16.dp, vertical = 8.dp),
                                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                                    ) {
                                        if (discoverMode == 0) {
                                            Button(onClick = { loadDiscover(0) }) { Text("每日推荐") }
                                            OutlinedButton(onClick = {
                                                discoverMode = 1
                                                discoverSelectedSource = "all"
                                                loadDiscover(1)
                                            }) { Text("已登录账号歌单") }
                                        } else {
                                            OutlinedButton(onClick = {
                                                discoverMode = 0
                                                discoverSelectedSource = "all"
                                                loadDiscover(0)
                                            }) { Text("每日推荐") }
                                            Button(onClick = { loadDiscover(1) }) { Text("已登录账号歌单") }
                                        }
                                    }
                                    if (discoverSourceTabs.size > 1) {
                                        val totalCount = remember(discoverSourceTabs) { discoverSourceTabs.sumOf { it.playlists.size } }
                                        LazyRow(
                                            modifier = Modifier
                                                .fillMaxWidth()
                                                .padding(bottom = 8.dp),
                                            contentPadding = PaddingValues(horizontal = 16.dp),
                                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                                        ) {
                                            item(key = "all") {
                                                FilterChip(
                                                    selected = discoverSelectedSource == "all",
                                                    onClick = { discoverSelectedSource = "all" },
                                                    label = { Text("全部 ($totalCount)") }
                                                )
                                            }
                                            items(discoverSourceTabs, key = { it.source }) { tab ->
                                                val shortName = MusicDlClient.sourceDisplayName(tab.source)
                                                val countSuffix = if (tab.playlists.isNotEmpty()) " ${tab.playlists.size}" else ""
                                                FilterChip(
                                                    selected = discoverSelectedSource == tab.source,
                                                    onClick = { discoverSelectedSource = tab.source },
                                                    label = { Text("$shortName$countSuffix") }
                                                )
                                            }
                                        }
                                    }
                                    HorizontalDivider()
                                    val visibleDiscover = remember(discoverSourceTabs, discoverSelectedSource) {
                                        if (discoverSelectedSource == "all") {
                                            MusicDlClient.interleavePlaylistTabs(discoverSourceTabs)
                                        } else {
                                            discoverSourceTabs.firstOrNull { it.source == discoverSelectedSource }?.playlists.orEmpty()
                                        }
                                    }
                                    when {
                                        discoverLoading -> LoadingView("正在加载歌单...")
                                        discoverError != null -> ErrorRetryView(discoverError!!, onRetry = { loadDiscover(discoverMode) }, onOpenSettings = onOpenSettings)
                                        visibleDiscover.isEmpty() -> EmptyHintView("暂无歌单", "可切换渠道或在服务端配置对应平台 Cookie。")
                                        else -> {
                                            LazyColumn(modifier = Modifier.fillMaxSize()) {
                                                items(visibleDiscover, key = { "${it.source}:${it.id}" }) { card ->
                                                    CollectionCardRow(
                                                        name = card.name,
                                                        subtitle = buildString {
                                                            append(MusicDlClient.sourceDisplayName(card.source))
                                                            if (card.creator.isNotBlank()) append(" · ").append(card.creator)
                                                            if (card.trackCount > 0) append(" · ${card.trackCount} 首")
                                                        },
                                                        cover = MusicDlClient.resolveCoverUrl(context, card.cover, card.source),
                                                        onClick = {
                                                            openingDetail = true
                                                            scope.launch {
                                                                MusicDlClient.getPlaylistSongs(context, card)
                                                                    .onSuccess { songs ->
                                                                        openedPlaylist = OpenedPlaylistState(
                                                                            title = card.name,
                                                                            subtitle = "${card.source} · 共 ${songs.size} 首",
                                                                            songs = songs,
                                                                            canImport = card
                                                                        )
                                                                    }
                                                                    .onFailure {
                                                                        Toast.makeText(context, "加载歌单失败：${it.message}", Toast.LENGTH_LONG).show()
                                                                    }
                                                                openingDetail = false
                                                            }
                                                        }
                                                    )
                                                    HorizontalDivider()
                                                }
                                                item { Spacer(Modifier.height(96.dp)) }
                                            }
                                        }
                                    }
                                }
                            }
                        }

                        3 -> {
                            // Search Playlists or Parse Shared Link
                            if (!configured) {
                                NotConfiguredView(onOpenSettings)
                            } else {
                                Column(modifier = Modifier.fillMaxSize()) {
                                    Row(
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .padding(12.dp),
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                                    ) {
                                        OutlinedTextField(
                                            value = searchInput,
                                            onValueChange = { searchInput = it },
                                            placeholder = { Text("搜歌单名，或粘贴网易云/QQ/B站链接") },
                                            singleLine = true,
                                            modifier = Modifier.weight(1f)
                                        )
                                        Button(
                                            enabled = !searchLoading && searchInput.isNotBlank(),
                                            onClick = {
                                                val q = searchInput.trim()
                                                searchLoading = true
                                                searchError = null
                                                searchPlaylistResults = emptyList()
                                                parsedLinkSongs = emptyList()
                                                scope.launch {
                                                    if (q.startsWith("http://") || q.startsWith("https://")) {
                                                        MusicDlClient.searchSongs(context, q)
                                                            .onSuccess { songs ->
                                                                parsedLinkSongs = songs
                                                                if (songs.isEmpty()) searchError = "未从链接解析到歌曲"
                                                            }
                                                            .onFailure { searchError = it.message ?: "链接解析失败" }
                                                    } else {
                                                        MusicDlClient.searchPlaylists(context, q)
                                                            .onSuccess { list ->
                                                                searchPlaylistResults = list
                                                                if (list.isEmpty()) searchError = "未找到相关歌单"
                                                            }
                                                            .onFailure { searchError = it.message ?: "搜索歌单失败" }
                                                    }
                                                    searchLoading = false
                                                }
                                            }
                                        ) {
                                            Icon(Icons.Filled.Search, contentDescription = "搜索")
                                        }
                                    }
                                    HorizontalDivider()
                                    when {
                                        searchLoading -> LoadingView("正在请求 music-dl...")
                                        searchError != null -> ErrorRetryView(searchError!!, onRetry = {}, onOpenSettings = onOpenSettings)
                                        parsedLinkSongs.isNotEmpty() -> {
                                            LazyColumn(modifier = Modifier.fillMaxSize()) {
                                                itemsIndexed(parsedLinkSongs, key = { idx, s -> "${s.uniqueKey}_$idx" }) { idx, song ->
                                                    MusicDlSongRow(
                                                        song = song,
                                                        isFavorite = favKeys.contains(song.uniqueKey),
                                                        isSaved = savedTracks.containsKey(song.uniqueKey),
                                                        isDownloading = downloadingKeys.contains(song.uniqueKey),
                                                        onPlay = { MusicDlPlaybackHelper.playSongs(activity, parsedLinkSongs, idx, "链接解析") },
                                                        onToggleFavorite = {
                                                            val nowFav = MusicDlLocalStore.toggleFavorite(context, song)
                                                            Toast.makeText(
                                                                context,
                                                                if (nowFav) "已收藏：${song.name}" else "已取消收藏：${song.name}",
                                                                Toast.LENGTH_SHORT
                                                            ).show()
                                                        },
                                                        onAddToPlaylist = { songForPlaylist = song },
                                                        onSaveLocal = { requestSaveSong(song) }
                                                    )
                                                    HorizontalDivider()
                                                }
                                                item { Spacer(Modifier.height(96.dp)) }
                                            }
                                        }
                                        searchPlaylistResults.isNotEmpty() -> {
                                            LazyColumn(modifier = Modifier.fillMaxSize()) {
                                                items(searchPlaylistResults, key = { "${it.source}:${it.id}" }) { card ->
                                                    CollectionCardRow(
                                                        name = card.name,
                                                        subtitle = "${card.source} · ${card.creator.ifBlank { "歌单" }}",
                                                        cover = MusicDlClient.resolveCoverUrl(context, card.cover, card.source),
                                                        onClick = {
                                                            openingDetail = true
                                                            scope.launch {
                                                                MusicDlClient.getPlaylistSongs(context, card)
                                                                    .onSuccess { songs ->
                                                                        openedPlaylist = OpenedPlaylistState(
                                                                            title = card.name,
                                                                            subtitle = "${card.source} · 共 ${songs.size} 首",
                                                                            songs = songs,
                                                                            canImport = card
                                                                        )
                                                                    }
                                                                    .onFailure {
                                                                        Toast.makeText(context, "打开歌单失败：${it.message}", Toast.LENGTH_LONG).show()
                                                                    }
                                                                openingDetail = false
                                                            }
                                                        }
                                                    )
                                                    HorizontalDivider()
                                                }
                                                item { Spacer(Modifier.height(96.dp)) }
                                            }
                                        }
                                        else -> {
                                            EmptyHintView(
                                                title = "搜索歌单或粘贴分享链接",
                                                subtitle = "支持直接搜索各平台公开歌单，也支持粘贴网易云、QQ 音乐、B 站收藏夹等链接直接解析曲目。"
                                            )
                                        }
                                    }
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

    if (showSiteSwitcher) {
        SiteSwitcherDialog(
            onDismiss = { showSiteSwitcher = false },
            onManageSites = onOpenSettings
        )
    }

    if (showCreateDialog) {
        var name by remember { mutableStateOf("") }
        var desc by remember { mutableStateOf("") }
        AlertDialog(
            onDismissRequest = { showCreateDialog = false },
            title = { Text("新建服务端歌单") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedTextField(
                        value = name,
                        onValueChange = { name = it },
                        label = { Text("歌单名称") },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth()
                    )
                    OutlinedTextField(
                        value = desc,
                        onValueChange = { desc = it },
                        label = { Text("简介（可选）") },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth()
                    )
                }
            },
            confirmButton = {
                Button(
                    enabled = name.isNotBlank(),
                    onClick = {
                        showCreateDialog = false
                        scope.launch {
                            MusicDlClient.createCollection(context, name, desc)
                                .onSuccess {
                                    Toast.makeText(context, "已创建歌单「$name」", Toast.LENGTH_SHORT).show()
                                    loadCollections()
                                }
                                .onFailure {
                                    Toast.makeText(context, "创建失败：${it.message}", Toast.LENGTH_LONG).show()
                                }
                        }
                    }
                ) { Text("创建") }
            },
            dismissButton = {
                TextButton(onClick = { showCreateDialog = false }) { Text("取消") }
            }
        )
    }
}

@Composable
private fun PlaylistSongsDetailView(
    detail: OpenedPlaylistState,
    favKeys: Set<String>,
    savedTracks: Map<String, String>,
    downloadingKeys: Set<String>,
    onPlayAll: (Int) -> Unit,
    onToggleFavorite: (MusicDlSong) -> Unit,
    onAddToPlaylist: (MusicDlSong) -> Unit,
    onSaveSong: (MusicDlSong) -> Unit,
    onSaveAll: () -> Unit,
    onImport: (() -> Unit)?,
) {
    Column(modifier = Modifier.fillMaxSize()) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp, vertical = 10.dp),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Button(onClick = { onPlayAll(0) }, enabled = detail.songs.isNotEmpty()) {
                Icon(Icons.Filled.PlayArrow, contentDescription = null)
                Spacer(Modifier.width(4.dp))
                Text("播放(${detail.songs.size})")
            }
            OutlinedButton(onClick = onSaveAll, enabled = detail.songs.isNotEmpty()) {
                Icon(Icons.Filled.CloudDownload, contentDescription = null, modifier = Modifier.size(18.dp))
                Spacer(Modifier.width(4.dp))
                Text("整单存本地")
            }
            if (onImport != null) {
                FilledTonalButton(onClick = onImport) {
                    Text("导入服务端")
                }
            }
        }
        HorizontalDivider()
        if (detail.songs.isEmpty()) {
            EmptyHintView("歌单里还没有歌曲", "可以在搜索结果里点击「+歌单」图标加入歌曲。")
        } else {
            LazyColumn(modifier = Modifier.fillMaxSize()) {
                itemsIndexed(detail.songs, key = { idx, s -> "${s.uniqueKey}_$idx" }) { idx, song ->
                    MusicDlSongRow(
                        song = song,
                        isFavorite = favKeys.contains(song.uniqueKey),
                        isSaved = savedTracks.containsKey(song.uniqueKey),
                        isDownloading = downloadingKeys.contains(song.uniqueKey),
                        onPlay = { onPlayAll(idx) },
                        onToggleFavorite = { onToggleFavorite(song) },
                        onAddToPlaylist = { onAddToPlaylist(song) },
                        onSaveLocal = { onSaveSong(song) },
                    )
                    HorizontalDivider()
                }
                item { Spacer(Modifier.height(96.dp)) }
            }
        }
    }
}

@Composable
private fun CollectionCardRow(
    name: String,
    subtitle: String,
    cover: String,
    onClick: () -> Unit,
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clickable(onClick = onClick)
            .padding(horizontal = 16.dp, vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Box(
            modifier = Modifier
                .size(52.dp)
                .clip(RoundedCornerShape(10.dp))
                .background(MaterialTheme.colorScheme.surfaceVariant),
            contentAlignment = Alignment.Center
        ) {
            Icon(
                imageVector = Icons.Filled.LibraryMusic,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.onSurfaceVariant
            )
            if (cover.isNotBlank()) {
                AsyncImage(
                    model = cover,
                    contentDescription = name,
                    contentScale = ContentScale.Crop,
                    modifier = Modifier.matchParentSize()
                )
            }
        }
        Spacer(Modifier.width(12.dp))
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = name,
                style = MaterialTheme.typography.bodyLarge,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
            Spacer(Modifier.height(2.dp))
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

@Composable
private fun NotConfiguredView(onOpenSettings: () -> Unit) {
    Box(modifier = Modifier.fillMaxSize().padding(24.dp), contentAlignment = Alignment.Center) {
        Column(
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Text("尚未配置 music-dl 服务器", style = MaterialTheme.typography.titleMedium)
            Text(
                "配置后即可直接浏览服务端歌单、推荐歌单，并支持一键播放与保存到本地。",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
            Button(onClick = onOpenSettings) {
                Icon(Icons.Filled.Settings, contentDescription = null)
                Spacer(Modifier.width(6.dp))
                Text("前往配置")
            }
        }
    }
}

@Composable
private fun LoadingView(text: String) {
    Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
        Column(
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            CircularProgressIndicator()
            Text(text, style = MaterialTheme.typography.bodyMedium)
        }
    }
}

@Composable
private fun ErrorRetryView(
    message: String,
    onRetry: () -> Unit,
    onOpenSettings: () -> Unit,
) {
    Box(modifier = Modifier.fillMaxSize().padding(24.dp), contentAlignment = Alignment.Center) {
        Column(
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Text(message, color = MaterialTheme.colorScheme.error)
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Button(onClick = onRetry) { Text("重试") }
                OutlinedButton(onClick = onOpenSettings) { Text("检查设置") }
            }
        }
    }
}

@Composable
private fun EmptyHintView(title: String, subtitle: String) {
    Box(modifier = Modifier.fillMaxSize().padding(24.dp), contentAlignment = Alignment.Center) {
        Column(
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Text(title, style = MaterialTheme.typography.titleMedium)
            Text(
                subtitle,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
    }
}
