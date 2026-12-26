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
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.fragment.app.FragmentManager
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.CloudDownload
import androidx.compose.material.icons.filled.Dns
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
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.ComposeView
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.ViewCompositionStrategy
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import coil3.compose.AsyncImage
import kotlinx.coroutines.launch
import org.akanework.gramophone.ui.GramophoneTheme
import org.akanework.gramophone.ui.MainActivity
import org.akanework.gramophone.ui.fragments.BaseFragment

class MusicDlRecommendTabFragment : BaseFragment(null) {
    private val _isActiveOnScreen = MutableStateFlow(false)
    private val isActiveOnScreen: StateFlow<Boolean> = _isActiveOnScreen.asStateFlow()

    private val backStackListener = FragmentManager.OnBackStackChangedListener {
        updateActiveState()
    }

    private fun updateActiveState() {
        val hostActivity = activity
        val noOverlayFragment = hostActivity?.supportFragmentManager?.backStackEntryCount == 0
        val parentVisible = parentFragment?.isHidden != true
        _isActiveOnScreen.value = isResumed && parentVisible && noOverlayFragment
    }

    override fun onResume() {
        super.onResume()
        requireActivity().supportFragmentManager.addOnBackStackChangedListener(backStackListener)
        updateActiveState()
    }

    override fun onPause() {
        requireActivity().supportFragmentManager.removeOnBackStackChangedListener(backStackListener)
        _isActiveOnScreen.value = false
        super.onPause()
    }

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
                        isActiveOnScreenFlow = isActiveOnScreen,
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
    val coverUrl: String = "",
    val importCard: MusicDlPlaylistCard? = null,
)

@Composable
private fun HomeRecommendPlaylistsScreen(
    activity: MainActivity,
    isActiveOnScreenFlow: StateFlow<Boolean>,
    onOpenSettings: () -> Unit,
    onOpenHub: () -> Unit,
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val favorites by MusicDlLocalStore.favorites.collectAsState()
    val savedTracks by MusicDlLocalStore.savedTracks.collectAsState()
    val downloadingKeys by MusicDlLocalStore.downloadingKeys.collectAsState()
    val isActiveOnScreen by isActiveOnScreenFlow.collectAsState()
    val playerExpanded by activity.playerBottomSheet.isExpandedState.collectAsState()
    val siteVersion by MusicDlPrefs.activeSiteVersion.collectAsState()
    val savedSites = remember(siteVersion) { MusicDlPrefs.getSites(context) }
    val activeSiteName = remember(siteVersion) { MusicDlPrefs.getActiveSiteDisplayName(context) }
    val favKeys = remember(favorites) { favorites.map { it.uniqueKey }.toSet() }

    // 0 = 每日推荐, 1 = 服务端歌单, 2 = 账号歌单
    var mode by remember { mutableIntStateOf(0) }
    var loading by remember { mutableStateOf(false) }
    var errorMsg by remember { mutableStateOf<String?>(null) }
    var sourceTabs by remember { mutableStateOf<List<MusicDlPlaylistSourceTab>>(emptyList()) }
    var selectedSource by remember { mutableStateOf("all") }
    var serverCollections by remember { mutableStateOf<List<MusicDlCollection>>(emptyList()) }
    var openedPlaylist by remember { mutableStateOf<HomeOpenedPlaylist?>(null) }
    var openingDetail by remember { mutableStateOf(false) }
    var songForPlaylist by remember { mutableStateOf<MusicDlSong?>(null) }
    var songForQuality by remember { mutableStateOf<MusicDlSong?>(null) }
    var showSiteSwitcher by remember { mutableStateOf(false) }

    BackHandler(enabled = openedPlaylist != null && isActiveOnScreen && !playerExpanded) {
        openedPlaylist = null
    }

    fun loadData(targetMode: Int) {
        if (!MusicDlPrefs.isConfigured(context)) return
        loading = true
        errorMsg = null
        scope.launch {
            when (targetMode) {
                0 -> {
                    MusicDlClient.getRecommendPlaylistTabs(context)
                        .onSuccess { tabs ->
                            sourceTabs = tabs
                            if (selectedSource != "all" && tabs.none { it.source == selectedSource }) {
                                selectedSource = "all"
                            }
                        }
                        .onFailure { errorMsg = it.message ?: "加载推荐歌单失败" }
                }
                1 -> {
                    MusicDlClient.getCollections(context, includeImported = true)
                        .onSuccess { serverCollections = it }
                        .onFailure { errorMsg = it.message ?: "加载服务端歌单失败" }
                }
                2 -> {
                    MusicDlClient.getUserPlaylistTabs(context)
                        .onSuccess { tabs ->
                            sourceTabs = tabs
                            if (selectedSource != "all" && tabs.none { it.source == selectedSource }) {
                                selectedSource = "all"
                            }
                        }
                        .onFailure { errorMsg = it.message ?: "加载账号歌单失败" }
                }
            }
            loading = false
        }
    }

    LaunchedEffect(mode, siteVersion) {
        openedPlaylist = null
        selectedSource = "all"
        sourceTabs = emptyList()
        serverCollections = emptyList()
        loadData(mode)
    }

    val activeSourceTab = remember(sourceTabs, selectedSource) {
        if (selectedSource == "all") null else sourceTabs.firstOrNull { it.source == selectedSource }
    }
    val visiblePlaylistCards = remember(sourceTabs, selectedSource) {
        if (selectedSource == "all") {
            MusicDlClient.interleavePlaylistTabs(sourceTabs)
        } else {
            sourceTabs.firstOrNull { it.source == selectedSource }?.playlists.orEmpty()
        }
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
                // DsoMusic-inspired playlist hero header with cover artwork
                Surface(
                    color = MaterialTheme.colorScheme.surfaceContainerLow,
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(start = 4.dp, end = 12.dp, top = 10.dp, bottom = 10.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        IconButton(onClick = { openedPlaylist = null }) {
                            Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "返回推荐歌单")
                        }
                        Box(
                            modifier = Modifier
                                .size(54.dp)
                                .clip(RoundedCornerShape(12.dp))
                                .background(MaterialTheme.colorScheme.surfaceContainerHigh),
                            contentAlignment = Alignment.Center
                        ) {
                            Icon(
                                imageVector = Icons.Filled.LibraryMusic,
                                contentDescription = null,
                                tint = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.6f),
                                modifier = Modifier.size(24.dp)
                            )
                            if (detail.coverUrl.isNotBlank()) {
                                AsyncImage(
                                    model = detail.coverUrl,
                                    contentDescription = detail.title,
                                    contentScale = ContentScale.Crop,
                                    modifier = Modifier.matchParentSize()
                                )
                            }
                        }
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = detail.title,
                                style = MaterialTheme.typography.titleSmall.copy(
                                    fontSize = 15.sp,
                                    fontWeight = FontWeight.SemiBold
                                ),
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                            Spacer(Modifier.height(2.dp))
                            Text(
                                text = detail.subtitle,
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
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
                                Icon(Icons.Filled.LibraryAdd, contentDescription = "导入服务端", modifier = Modifier.size(20.dp))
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
                            Icon(Icons.Filled.CloudDownload, contentDescription = "整单存本地", modifier = Modifier.size(20.dp))
                        }
                        Button(
                            onClick = { MusicDlPlaybackHelper.playSongs(activity, detail.songs, 0, detail.title) },
                            enabled = detail.songs.isNotEmpty(),
                            shape = RoundedCornerShape(20.dp),
                            contentPadding = PaddingValues(horizontal = 14.dp, vertical = 6.dp)
                        ) {
                            Icon(Icons.Filled.PlayArrow, contentDescription = null, modifier = Modifier.size(18.dp))
                            Spacer(Modifier.width(2.dp))
                            Text("播放", style = MaterialTheme.typography.labelLarge)
                        }
                    }
                }
                HorizontalDivider(thickness = 0.5.dp, color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.45f))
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
                        MusicDlInsetDivider()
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
                    if (savedSites.size > 1) {
                        TextButton(onClick = { showSiteSwitcher = true }) {
                            Icon(Icons.Filled.Dns, contentDescription = "切换站点", modifier = Modifier.size(16.dp))
                            Spacer(Modifier.width(4.dp))
                            Text(activeSiteName, maxLines = 1, overflow = TextOverflow.Ellipsis)
                        }
                    }
                    TextButton(onClick = onOpenHub) {
                        Text("收藏(${favorites.size})")
                    }
                    IconButton(onClick = { loadData(mode) }, enabled = !loading) {
                        Icon(Icons.Filled.Refresh, contentDescription = "刷新推荐歌单")
                    }
                }
                if ((mode == 0 || mode == 2) && sourceTabs.size > 1) {
                    val totalCount = remember(sourceTabs) { sourceTabs.sumOf { it.playlists.size } }
                    LazyRow(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(bottom = 8.dp),
                        contentPadding = PaddingValues(horizontal = 12.dp),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        item(key = "all") {
                            FilterChip(
                                selected = selectedSource == "all",
                                onClick = { selectedSource = "all" },
                                label = { Text("全部 ($totalCount)") }
                            )
                        }
                        items(sourceTabs, key = { it.source }) { tab ->
                            val shortName = MusicDlClient.sourceDisplayName(tab.source)
                            val countSuffix = if (tab.playlists.isNotEmpty()) " ${tab.playlists.size}" else ""
                            FilterChip(
                                selected = selectedSource == tab.source,
                                onClick = { selectedSource = tab.source },
                                label = { Text("$shortName$countSuffix") }
                            )
                        }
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
                            // DsoMusic-style compact 2-column horizontal playlist tiles
                            LazyVerticalGrid(
                                columns = GridCells.Adaptive(minSize = 168.dp),
                                contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 12.dp, bottom = 112.dp),
                                horizontalArrangement = Arrangement.spacedBy(12.dp),
                                verticalArrangement = Arrangement.spacedBy(12.dp),
                                modifier = Modifier.fillMaxSize()
                            ) {
                                items(serverCollections, key = { it.id }) { col ->
                                    val resolvedCover = MusicDlClient.resolveCoverUrl(context, col.cover, col.source)
                                    CompactCollectionTile(
                                        name = col.name,
                                        subtitle = buildString {
                                            if (col.trackCount > 0) append("${col.trackCount} 首")
                                            else append(col.creator.ifBlank { "服务端歌单" })
                                            if (col.isImported) append(" · ${MusicDlClient.sourceDisplayName(col.source)}")
                                        },
                                        coverUrl = resolvedCover,
                                        onClick = {
                                            openingDetail = true
                                            scope.launch {
                                                MusicDlClient.getCollectionSongs(context, col.id)
                                                    .onSuccess { songs ->
                                                        openedPlaylist = HomeOpenedPlaylist(
                                                            title = col.name,
                                                            subtitle = "共 ${songs.size} 首",
                                                            songs = songs,
                                                            coverUrl = resolvedCover,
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
                    activeSourceTab != null && activeSourceTab.error.isNotBlank() && visiblePlaylistCards.isEmpty() -> {
                        Box(modifier = Modifier.fillMaxSize().padding(24.dp), contentAlignment = Alignment.Center) {
                            Column(
                                horizontalAlignment = Alignment.CenterHorizontally,
                                verticalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                Text(
                                    "${MusicDlClient.sourceDisplayName(activeSourceTab.source)}：${activeSourceTab.error}",
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                                TextButton(onClick = { loadData(mode) }) { Text("重新加载") }
                            }
                        }
                    }
                    visiblePlaylistCards.isEmpty() -> {
                        Box(modifier = Modifier.fillMaxSize().padding(24.dp), contentAlignment = Alignment.Center) {
                            Text(
                                if (selectedSource == "all") "暂无推荐歌单，请先在设置中登录 music-dl"
                                else "${MusicDlClient.sourceDisplayName(selectedSource)} 暂无歌单",
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    }
                    else -> {
                        LazyVerticalGrid(
                            columns = GridCells.Adaptive(minSize = 118.dp),
                            contentPadding = PaddingValues(start = 14.dp, end = 14.dp, top = 12.dp, bottom = 112.dp),
                            horizontalArrangement = Arrangement.spacedBy(12.dp),
                            verticalArrangement = Arrangement.spacedBy(16.dp),
                            modifier = Modifier.fillMaxSize()
                        ) {
                            items(visiblePlaylistCards, key = { "${it.source}:${it.id}" }) { card ->
                                val resolvedCover = MusicDlClient.resolveCoverUrl(context, card.cover, card.source)
                                RecommendPlaylistGridCard(
                                    name = card.name,
                                    badge = MusicDlClient.sourceDisplayName(card.source),
                                    countBadge = if (card.trackCount > 0) "${card.trackCount}首" else "",
                                    subtitle = card.creator.ifBlank { "" },
                                    coverUrl = resolvedCover,
                                    onClick = {
                                        openingDetail = true
                                        scope.launch {
                                            MusicDlClient.getPlaylistSongs(context, card)
                                                .onSuccess { songs ->
                                                    openedPlaylist = HomeOpenedPlaylist(
                                                        title = card.name,
                                                        subtitle = "${MusicDlClient.sourceDisplayName(card.source)} · 共 ${songs.size} 首",
                                                        songs = songs,
                                                        coverUrl = resolvedCover,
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

    if (showSiteSwitcher) {
        SiteSwitcherDialog(
            onDismiss = { showSiteSwitcher = false },
            onManageSites = onOpenSettings
        )
    }
}

@Composable
private fun CompactCollectionTile(
    name: String,
    subtitle: String,
    coverUrl: String,
    onClick: () -> Unit,
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(12.dp))
            .clickable(onClick = onClick)
            .padding(vertical = 4.dp, horizontal = 2.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        Box(
            modifier = Modifier
                .size(54.dp)
                .clip(RoundedCornerShape(10.dp))
                .background(MaterialTheme.colorScheme.surfaceContainerHigh),
            contentAlignment = Alignment.Center
        ) {
            Icon(
                imageVector = Icons.Filled.LibraryMusic,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.6f),
                modifier = Modifier.size(22.dp)
            )
            if (coverUrl.isNotBlank()) {
                AsyncImage(
                    model = coverUrl,
                    contentDescription = name,
                    contentScale = ContentScale.Crop,
                    modifier = Modifier.matchParentSize()
                )
            }
        }
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = name,
                style = MaterialTheme.typography.bodyMedium.copy(
                    fontSize = 14.sp,
                    fontWeight = FontWeight.Medium
                ),
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
            Spacer(Modifier.height(3.dp))
            Text(
                text = subtitle,
                style = MaterialTheme.typography.bodySmall.copy(fontSize = 11.5.sp),
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }
    }
}

@Composable
private fun RecommendPlaylistGridCard(
    name: String,
    badge: String,
    countBadge: String = "",
    subtitle: String,
    coverUrl: String,
    onClick: () -> Unit,
) {
    // DsoMusic-style borderless clean cover card with subtle gradient overlay
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(14.dp))
            .clickable(onClick = onClick)
    ) {
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .aspectRatio(1f)
                .clip(RoundedCornerShape(14.dp))
                .background(MaterialTheme.colorScheme.surfaceContainerHigh),
            contentAlignment = Alignment.Center
        ) {
            Icon(
                imageVector = Icons.Filled.LibraryMusic,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.55f),
                modifier = Modifier.size(32.dp)
            )
            if (coverUrl.isNotBlank()) {
                AsyncImage(
                    model = coverUrl,
                    contentDescription = name,
                    contentScale = ContentScale.Crop,
                    modifier = Modifier.matchParentSize()
                )
            }
            if (countBadge.isNotBlank()) {
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(34.dp)
                        .align(Alignment.BottomCenter)
                        .background(
                            Brush.verticalGradient(
                                colors = listOf(Color.Transparent, Color.Black.copy(alpha = 0.48f))
                            )
                        )
                )
                Text(
                    text = countBadge,
                    style = MaterialTheme.typography.labelSmall.copy(fontSize = 10.sp),
                    color = Color.White,
                    modifier = Modifier
                        .align(Alignment.BottomStart)
                        .padding(horizontal = 8.dp, vertical = 5.dp)
                )
            }
            if (badge.isNotBlank()) {
                Surface(
                    shape = RoundedCornerShape(8.dp),
                    color = Color.Black.copy(alpha = 0.42f),
                    modifier = Modifier
                        .align(Alignment.TopEnd)
                        .padding(6.dp)
                ) {
                    Text(
                        text = badge,
                        style = MaterialTheme.typography.labelSmall.copy(fontSize = 10.sp),
                        color = Color.White,
                        modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp)
                    )
                }
            }
        }
        Spacer(Modifier.height(7.dp))
        Text(
            text = name,
            style = MaterialTheme.typography.bodyMedium.copy(
                fontSize = 13.sp,
                lineHeight = 18.sp,
                fontWeight = FontWeight.Medium
            ),
            maxLines = 2,
            minLines = 2,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.padding(horizontal = 2.dp)
        )
        if (subtitle.isNotBlank()) {
            Spacer(Modifier.height(2.dp))
            Text(
                text = subtitle,
                style = MaterialTheme.typography.bodySmall.copy(fontSize = 11.sp),
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.padding(horizontal = 2.dp)
            )
        }
    }
}
