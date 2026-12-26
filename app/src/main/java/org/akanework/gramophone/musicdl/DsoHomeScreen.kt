package org.akanework.gramophone.musicdl

import android.content.Intent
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
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material.icons.automirrored.filled.QueueMusic
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.CloudDownload
import androidx.compose.material.icons.filled.Dns
import androidx.compose.material.icons.filled.Download
import androidx.compose.material.icons.filled.Favorite
import androidx.compose.material.icons.filled.Folder
import androidx.compose.material.icons.filled.FolderOpen
import androidx.compose.material.icons.filled.LibraryAdd
import androidx.compose.material.icons.filled.LibraryMusic
import androidx.compose.material.icons.filled.Menu
import androidx.compose.material.icons.filled.MusicNote
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material.icons.filled.Shuffle
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DrawerValue
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalDrawerSheet
import androidx.compose.material3.ModalNavigationDrawer
import androidx.compose.material3.NavigationDrawerItem
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberDrawerState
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
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.media3.common.MediaItem
import coil3.compose.AsyncImage
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import org.akanework.gramophone.logic.setMediaItemsWithTitle
import org.akanework.gramophone.ui.MainActivity
import org.akanework.gramophone.ui.fragments.SearchFragment
import org.akanework.gramophone.ui.fragments.settings.MainSettingsActivity
import uk.akane.libphonograph.items.Playlist

private sealed interface DsoSubPage {
    data object LocalSongs : DsoSubPage
    data object Downloads : DsoSubPage
    data object Favorites : DsoSubPage
    data object LocalPlaylists : DsoSubPage
    data class LocalPlaylistDetail(val playlist: Playlist) : DsoSubPage
    data class OnlinePlaylistDetail(
        val title: String,
        val subtitle: String,
        val coverUrl: String,
        val songs: List<MusicDlSong>,
        val importCard: MusicDlPlaylistCard? = null,
    ) : DsoSubPage
}

private data class DsoQuote(val text: String, val author: String, val source: String)

private val dsoQuotes = listOf(
    DsoQuote("有约不来过夜半，\n闲敲棋子落灯花。", "赵师秀", "约客"),
    DsoQuote("醉后不知天在水，\n满船清梦压星河。", "唐温如", "题龙阳县青草湖"),
    DsoQuote("人间有味是清欢，\n且听风吟入听澜。", "听澜", "每日乐语"),
    DsoQuote("浮生若梦，\n为欢几何。", "李白", "春夜宴从弟桃花园序"),
    DsoQuote("山高水长，\n听歌的人总会在旋律里重逢。", "听澜", "乐记"),
)

private val DsoCoralIconBg = Color(0xFFF37D7D)

@Composable
fun DsoMusicHomeScreen(
    activity: MainActivity,
    noOverlayBackStackFlow: StateFlow<Boolean>,
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val drawerState = rememberDrawerState(DrawerValue.Closed)
    val pagerState = rememberPagerState(initialPage = 0, pageCount = { 2 })

    val localSongs by activity.reader.songListFlow.collectAsState(initial = emptyList())
    val localPlaylists by activity.reader.playlistListFlow.collectAsState(initial = emptyList())
    val favorites by MusicDlLocalStore.favorites.collectAsState()
    val savedTracks by MusicDlLocalStore.savedTracks.collectAsState()
    val downloadingKeys by MusicDlLocalStore.downloadingKeys.collectAsState()
    val downloadTasks by MusicDlLocalStore.downloadTasks.collectAsState()
    val playerExpanded by activity.playerBottomSheet.isExpandedState.collectAsState()
    val noOverlayBackStack by noOverlayBackStackFlow.collectAsState()
    val siteVersion by MusicDlPrefs.activeSiteVersion.collectAsState()
    val dirVersion by MusicDlPrefs.downloadDirVersion.collectAsState()

    val savedSites = remember(siteVersion) { MusicDlPrefs.getSites(context) }
    val activeSite = remember(siteVersion) { MusicDlPrefs.getActiveSite(context) }
    val activeSiteName = remember(siteVersion) { MusicDlPrefs.getActiveSiteDisplayName(context) }
    val downloadDirDisplay = remember(dirVersion) { MusicDlPrefs.getDownloadDirDisplayPath(context) }
    val favKeys = remember(favorites) { favorites.map { it.uniqueKey }.toSet() }

    var savedFileCount by remember { mutableIntStateOf(0) }
    LaunchedEffect(dirVersion, downloadTasks.size) {
        savedFileCount = withContext(Dispatchers.IO) {
            MusicDlLocalStore.scanSavedAudioEntries(context).size
        }
    }

    // Navigation & dialog state
    var subPage by remember { mutableStateOf<DsoSubPage?>(null) }
    var openingDetail by remember { mutableStateOf(false) }
    var showCreateDialog by remember { mutableStateOf(false) }
    var showSiteSwitcher by remember { mutableStateOf(false) }
    var showDirPicker by remember { mutableStateOf(false) }
    var songForPlaylist by remember { mutableStateOf<MusicDlSong?>(null) }
    var songForQuality by remember { mutableStateOf<MusicDlSong?>(null) }

    // Online playlists state (Mine tab -> "在线歌单")
    // 0 = 服务端歌单, 1 = 账号歌单
    var mineOnlineMode by remember { mutableIntStateOf(0) }
    var serverCollections by remember { mutableStateOf<List<MusicDlCollection>>(emptyList()) }
    var userPlaylistTabs by remember { mutableStateOf<List<MusicDlPlaylistSourceTab>>(emptyList()) }
    var mineOnlineLoading by remember { mutableStateOf(false) }
    var mineOnlineError by remember { mutableStateOf<String?>(null) }

    // Home recommend state (Home tab -> "歌单推荐")
    var recommendTabs by remember { mutableStateOf<List<MusicDlPlaylistSourceTab>>(emptyList()) }
    var selectedRecSource by remember { mutableStateOf("all") }
    var recLoading by remember { mutableStateOf(false) }
    var recError by remember { mutableStateOf<String?>(null) }
    var quoteIdx by remember { mutableIntStateOf(0) }

    fun openMusicDlSettings() {
        context.startActivity(Intent(context, MusicDlSettingsActivity::class.java))
    }

    fun loadMineOnline() {
        if (!MusicDlPrefs.isConfigured(context)) {
            serverCollections = emptyList()
            userPlaylistTabs = emptyList()
            return
        }
        mineOnlineLoading = true
        mineOnlineError = null
        scope.launch {
            if (mineOnlineMode == 0) {
                MusicDlClient.getCollections(context, includeImported = true)
                    .onSuccess { serverCollections = it }
                    .onFailure { mineOnlineError = it.message ?: "加载服务端歌单失败" }
            } else {
                MusicDlClient.getUserPlaylistTabs(context)
                    .onSuccess { userPlaylistTabs = it }
                    .onFailure { mineOnlineError = it.message ?: "加载账号歌单失败" }
            }
            mineOnlineLoading = false
        }
    }

    fun loadRecommend() {
        if (!MusicDlPrefs.isConfigured(context)) {
            recommendTabs = emptyList()
            return
        }
        recLoading = true
        recError = null
        scope.launch {
            MusicDlClient.getRecommendPlaylistTabs(context)
                .onSuccess { tabs ->
                    recommendTabs = tabs
                    if (selectedRecSource != "all" && tabs.none { it.source == selectedRecSource }) {
                        selectedRecSource = "all"
                    }
                }
                .onFailure { recError = it.message ?: "加载推荐歌单失败" }
            recLoading = false
        }
    }

    LaunchedEffect(siteVersion, mineOnlineMode) {
        loadMineOnline()
    }

    LaunchedEffect(siteVersion) {
        selectedRecSource = "all"
        loadRecommend()
    }

    // Back gesture support: close drawer -> pop subpage
    BackHandler(enabled = drawerState.isOpen && !playerExpanded && noOverlayBackStack) {
        scope.launch { drawerState.close() }
    }
    BackHandler(enabled = !drawerState.isOpen && subPage != null && !playerExpanded && noOverlayBackStack) {
        subPage = when (subPage) {
            is DsoSubPage.LocalPlaylistDetail -> DsoSubPage.LocalPlaylists
            else -> null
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

    fun openOnlineCard(card: MusicDlPlaylistCard) {
        openingDetail = true
        val resolvedCover = MusicDlClient.resolveCoverUrl(context, card.cover, card.source)
        scope.launch {
            MusicDlClient.getPlaylistSongs(context, card)
                .onSuccess { songs ->
                    subPage = DsoSubPage.OnlinePlaylistDetail(
                        title = card.name,
                        subtitle = "${MusicDlClient.sourceDisplayName(card.source)} · 共 ${songs.size} 首",
                        coverUrl = resolvedCover,
                        songs = songs,
                        importCard = card,
                    )
                }
                .onFailure {
                    Toast.makeText(context, "打开歌单失败：${it.message}", Toast.LENGTH_LONG).show()
                }
            openingDetail = false
        }
    }

    fun openServerCollection(col: MusicDlCollection) {
        openingDetail = true
        val resolvedCover = MusicDlClient.resolveCoverUrl(context, col.cover, col.source)
        scope.launch {
            MusicDlClient.getCollectionSongs(context, col.id)
                .onSuccess { songs ->
                    subPage = DsoSubPage.OnlinePlaylistDetail(
                        title = col.name,
                        subtitle = "共 ${songs.size} 首",
                        coverUrl = resolvedCover,
                        songs = songs,
                    )
                }
                .onFailure {
                    Toast.makeText(context, "打开歌单失败：${it.message}", Toast.LENGTH_LONG).show()
                }
            openingDetail = false
        }
    }

    ModalNavigationDrawer(
        drawerState = drawerState,
        gesturesEnabled = subPage == null,
        drawerContent = {
            ModalDrawerSheet(
                drawerContainerColor = MaterialTheme.colorScheme.surface,
                modifier = Modifier.width(288.dp)
            ) {
                Column(
                    modifier = Modifier
                        .fillMaxHeight()
                        .padding(horizontal = 16.dp, vertical = 20.dp)
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(12.dp),
                        modifier = Modifier.padding(horizontal = 8.dp, vertical = 12.dp)
                    ) {
                        Box(
                            modifier = Modifier
                                .size(44.dp)
                                .clip(CircleShape)
                                .background(DsoCoralIconBg.copy(alpha = 0.16f)),
                            contentAlignment = Alignment.Center
                        ) {
                            Icon(
                                Icons.Filled.MusicNote,
                                contentDescription = null,
                                tint = MaterialTheme.colorScheme.primary,
                                modifier = Modifier.size(24.dp)
                            )
                        }
                        Column {
                            Text(
                                text = "听澜",
                                style = MaterialTheme.typography.titleLarge.copy(fontWeight = FontWeight.SemiBold)
                            )
                            Text(
                                text = activeSite?.let { "${it.displayName}${if (it.hasCookies) " · 已登录" else ""}" }
                                    ?: "未配置 Music-DL 站点",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                    }

                    HorizontalDivider(
                        modifier = Modifier.padding(vertical = 8.dp),
                        thickness = 0.5.dp,
                        color = MaterialTheme.colorScheme.outlineVariant
                    )

                    NavigationDrawerItem(
                        icon = { Icon(Icons.Filled.Dns, contentDescription = null) },
                        label = { Text("Music-DL 多站点设置") },
                        selected = false,
                        onClick = {
                            scope.launch { drawerState.close() }
                            openMusicDlSettings()
                        }
                    )
                    if (savedSites.size > 1) {
                        NavigationDrawerItem(
                            icon = { Icon(Icons.Filled.Refresh, contentDescription = null) },
                            label = { Text("切换站点（$activeSiteName）") },
                            selected = false,
                            onClick = {
                                scope.launch { drawerState.close() }
                                showSiteSwitcher = true
                            }
                        )
                    }
                    NavigationDrawerItem(
                        icon = { Icon(Icons.Filled.FolderOpen, contentDescription = null) },
                        label = { Text("下载目录（$downloadDirDisplay）", maxLines = 1, overflow = TextOverflow.Ellipsis) },
                        selected = false,
                        onClick = {
                            scope.launch { drawerState.close() }
                            showDirPicker = true
                        }
                    )
                    NavigationDrawerItem(
                        icon = { Icon(Icons.Filled.LibraryMusic, contentDescription = null) },
                        label = { Text("搜歌单 / 链接解析") },
                        selected = false,
                        onClick = {
                            scope.launch { drawerState.close() }
                            activity.startFragment(MusicDlHubFragment())
                        }
                    )
                    NavigationDrawerItem(
                        icon = { Icon(Icons.Filled.Refresh, contentDescription = null) },
                        label = { Text("刷新本地曲库") },
                        selected = false,
                        onClick = {
                            scope.launch { drawerState.close() }
                            activity.updateLibrary {
                                Toast.makeText(context, "本地曲库已刷新", Toast.LENGTH_SHORT).show()
                            }
                        }
                    )
                    NavigationDrawerItem(
                        icon = { Icon(Icons.Filled.Settings, contentDescription = null) },
                        label = { Text("播放器高级设置") },
                        selected = false,
                        onClick = {
                            scope.launch { drawerState.close() }
                            context.startActivity(Intent(context, MainSettingsActivity::class.java))
                        }
                    )
                }
            }
        }
    ) {
        Box(
            modifier = Modifier
                .fillMaxSize()
                .background(MaterialTheme.colorScheme.surface)
        ) {
            val currentSub = subPage
            if (currentSub != null) {
                DsoSubPageContainer(
                    subPage = currentSub,
                    activity = activity,
                    localSongs = localSongs,
                    localPlaylists = localPlaylists,
                    favorites = favorites,
                    favKeys = favKeys,
                    savedTracks = savedTracks,
                    downloadingKeys = downloadingKeys,
                    onBack = {
                        subPage = when (currentSub) {
                            is DsoSubPage.LocalPlaylistDetail -> DsoSubPage.LocalPlaylists
                            else -> null
                        }
                    },
                    onOpenLocalPlaylist = { pl -> subPage = DsoSubPage.LocalPlaylistDetail(pl) },
                    onAddToPlaylist = { song -> songForPlaylist = song },
                    onSaveSong = { song -> requestSave(song) },
                )
            } else {
                Column(modifier = Modifier.fillMaxSize()) {
                    // Exact DsoMusic top bar:  ☰     我的   首页     🔍
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .statusBarsPadding()
                            .height(52.dp)
                            .padding(horizontal = 8.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        IconButton(onClick = { scope.launch { drawerState.open() } }) {
                            Icon(
                                Icons.Filled.Menu,
                                contentDescription = "菜单",
                                tint = MaterialTheme.colorScheme.onSurface,
                                modifier = Modifier.size(23.dp)
                            )
                        }

                        Row(
                            modifier = Modifier.weight(1f),
                            horizontalArrangement = Arrangement.spacedBy(28.dp, Alignment.CenterHorizontally),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            DsoTopTabLabel(
                                text = "我的",
                                selected = pagerState.currentPage == 0,
                                onClick = { scope.launch { pagerState.animateScrollToPage(0) } }
                            )
                            DsoTopTabLabel(
                                text = "首页",
                                selected = pagerState.currentPage == 1,
                                onClick = { scope.launch { pagerState.animateScrollToPage(1) } }
                            )
                        }

                        IconButton(onClick = { activity.startFragment(SearchFragment()) }) {
                            Icon(
                                Icons.Filled.Search,
                                contentDescription = "搜索",
                                tint = MaterialTheme.colorScheme.onSurface,
                                modifier = Modifier.size(23.dp)
                            )
                        }
                    }

                    HorizontalPager(
                        state = pagerState,
                        modifier = Modifier.fillMaxSize()
                    ) { page ->
                        when (page) {
                            0 -> {
                                DsoMinePage(
                                    activeSite = activeSite,
                                    savedSiteCount = savedSites.size,
                                    localSongCount = localSongs.size,
                                    savedDownloadCount = savedFileCount,
                                    activeDownloadCount = downloadTasks.count { it.status == DownloadTaskStatus.DOWNLOADING },
                                    favoriteCount = favorites.size,
                                    localPlaylistCount = localPlaylists.size,
                                    mineOnlineMode = mineOnlineMode,
                                    serverCollections = serverCollections,
                                    userPlaylistTabs = userPlaylistTabs,
                                    onlineLoading = mineOnlineLoading,
                                    onlineError = mineOnlineError,
                                    onHeaderClick = {
                                        if (savedSites.size > 1) showSiteSwitcher = true else openMusicDlSettings()
                                    },
                                    onOpenLocalSongs = { subPage = DsoSubPage.LocalSongs },
                                    onOpenDownloads = { subPage = DsoSubPage.Downloads },
                                    onOpenFavorites = { subPage = DsoSubPage.Favorites },
                                    onOpenLocalPlaylists = { subPage = DsoSubPage.LocalPlaylists },
                                    onCreatePlaylist = {
                                        if (!MusicDlPrefs.isConfigured(context)) {
                                            openMusicDlSettings()
                                        } else {
                                            showCreateDialog = true
                                        }
                                    },
                                    onImportPlaylist = { activity.startFragment(MusicDlHubFragment()) },
                                    onSwitchOnlineMode = { mineOnlineMode = it },
                                    onRefreshOnline = { loadMineOnline() },
                                    onOpenCollection = { openServerCollection(it) },
                                    onOpenUserCard = { openOnlineCard(it) },
                                    onOpenSettings = { openMusicDlSettings() },
                                )
                            }
                            else -> {
                                DsoDiscoverHomePage(
                                    recommendTabs = recommendTabs,
                                    selectedSource = selectedRecSource,
                                    loading = recLoading,
                                    errorMsg = recError,
                                    savedSiteCount = savedSites.size,
                                    activeSiteName = activeSiteName,
                                    quote = dsoQuotes[quoteIdx % dsoQuotes.size],
                                    onNextQuote = { quoteIdx++ },
                                    onSelectSource = { selectedRecSource = it },
                                    onRefresh = { loadRecommend() },
                                    onOpenSiteSwitcher = { showSiteSwitcher = true },
                                    onOpenSettings = { openMusicDlSettings() },
                                    onOpenCard = { openOnlineCard(it) },
                                )
                            }
                        }
                    }
                }
            }

            if (openingDetail) {
                Surface(
                    color = MaterialTheme.colorScheme.scrim.copy(alpha = 0.25f),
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
            onManageSites = { openMusicDlSettings() }
        )
    }

    if (showDirPicker) {
        DownloadDirectoryDialog(
            onDismiss = { showDirPicker = false },
            onChanged = { activity.updateLibrary() }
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
                                    mineOnlineMode = 0
                                    loadMineOnline()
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
private fun DsoTopTabLabel(
    text: String,
    selected: Boolean,
    onClick: () -> Unit,
) {
    Text(
        text = text,
        fontSize = 16.5.sp,
        fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Normal,
        color = if (selected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurface,
        modifier = Modifier
            .clip(RoundedCornerShape(8.dp))
            .clickable(onClick = onClick)
            .padding(horizontal = 8.dp, vertical = 6.dp)
    )
}

@Composable
private fun DsoMinePage(
    activeSite: MusicDlSite?,
    savedSiteCount: Int,
    localSongCount: Int,
    savedDownloadCount: Int,
    activeDownloadCount: Int,
    favoriteCount: Int,
    localPlaylistCount: Int,
    mineOnlineMode: Int,
    serverCollections: List<MusicDlCollection>,
    userPlaylistTabs: List<MusicDlPlaylistSourceTab>,
    onlineLoading: Boolean,
    onlineError: String?,
    onHeaderClick: () -> Unit,
    onOpenLocalSongs: () -> Unit,
    onOpenDownloads: () -> Unit,
    onOpenFavorites: () -> Unit,
    onOpenLocalPlaylists: () -> Unit,
    onCreatePlaylist: () -> Unit,
    onImportPlaylist: () -> Unit,
    onSwitchOnlineMode: (Int) -> Unit,
    onRefreshOnline: () -> Unit,
    onOpenCollection: (MusicDlCollection) -> Unit,
    onOpenUserCard: (MusicDlPlaylistCard) -> Unit,
    onOpenSettings: () -> Unit,
) {
    val context = LocalContext.current
    val userCards = remember(userPlaylistTabs) { MusicDlClient.interleavePlaylistTabs(userPlaylistTabs) }

    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(start = 18.dp, end = 18.dp, top = 8.dp, bottom = 104.dp),
        verticalArrangement = Arrangement.spacedBy(18.dp)
    ) {
        // 1. DsoMusic top profile / brand row (like "Moriafly / Lv.7  >")
        item {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(12.dp))
                    .clickable(onClick = onHeaderClick)
                    .padding(vertical = 8.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Box(
                    modifier = Modifier
                        .size(46.dp)
                        .clip(CircleShape)
                        .background(MaterialTheme.colorScheme.surfaceContainerLow),
                    contentAlignment = Alignment.Center
                ) {
                    Icon(
                        Icons.Filled.MusicNote,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.primary,
                        modifier = Modifier.size(24.dp)
                    )
                }
                Spacer(Modifier.width(14.dp))
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = "听澜",
                        fontSize = 18.sp,
                        fontWeight = FontWeight.SemiBold,
                        color = MaterialTheme.colorScheme.onSurface
                    )
                    Spacer(Modifier.height(2.dp))
                    val siteSubtitle = when {
                        activeSite == null -> "点击配置 Music-DL 服务"
                        savedSiteCount > 1 -> "${activeSite.displayName} · 共 $savedSiteCount 个站点"
                        activeSite.hasCookies -> "${activeSite.displayName} · 已连接"
                        else -> activeSite.displayName
                    }
                    Text(
                        text = siteSubtitle,
                        fontSize = 12.sp,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
                Icon(
                    Icons.AutoMirrored.Filled.KeyboardArrowRight,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.65f),
                    modifier = Modifier.size(20.dp)
                )
            }
        }

        // 2. DsoMusic 2x2 Coral-Pink Quick Entry Tiles (Local Music / Downloads / Favorites / Local Playlists)
        item {
            Column(verticalArrangement = Arrangement.spacedBy(14.dp)) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(16.dp)
                ) {
                    DsoQuickTile(
                        icon = Icons.Filled.Folder,
                        iconBg = DsoCoralIconBg,
                        iconTint = Color.White,
                        title = "本地音乐",
                        subtitle = "$localSongCount 首",
                        onClick = onOpenLocalSongs,
                        modifier = Modifier.weight(1f)
                    )
                    DsoQuickTile(
                        icon = Icons.Filled.Download,
                        iconBg = DsoCoralIconBg,
                        iconTint = Color.White,
                        title = "下载管理",
                        subtitle = if (activeDownloadCount > 0) "下载中 $activeDownloadCount" else "$savedDownloadCount 首",
                        onClick = onOpenDownloads,
                        modifier = Modifier.weight(1f)
                    )
                }
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(16.dp)
                ) {
                    DsoQuickTile(
                        icon = Icons.Filled.Favorite,
                        iconBg = DsoCoralIconBg,
                        iconTint = Color.White,
                        title = "我的收藏",
                        subtitle = "$favoriteCount 首",
                        onClick = onOpenFavorites,
                        modifier = Modifier.weight(1f)
                    )
                    DsoQuickTile(
                        icon = Icons.AutoMirrored.Filled.QueueMusic,
                        iconBg = DsoCoralIconBg,
                        iconTint = Color.White,
                        title = "播放列表",
                        subtitle = "$localPlaylistCount 个",
                        onClick = onOpenLocalPlaylists,
                        modifier = Modifier.weight(1f)
                    )
                }
            }
        }

        // 3. DsoMusic "本地歌单" / quick actions row: [+ 新建歌单]  [⬇ 导入歌单]
        item {
            Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                Text(
                    text = "歌单管理",
                    fontSize = 13.5.sp,
                    fontWeight = FontWeight.SemiBold,
                    color = MaterialTheme.colorScheme.onSurface
                )
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(16.dp)
                ) {
                    DsoQuickTile(
                        icon = Icons.Filled.Add,
                        iconBg = MaterialTheme.colorScheme.surfaceContainerLow,
                        iconTint = MaterialTheme.colorScheme.onSurfaceVariant,
                        title = "新建歌单",
                        subtitle = null,
                        onClick = onCreatePlaylist,
                        modifier = Modifier.weight(1f)
                    )
                    DsoQuickTile(
                        icon = Icons.Filled.CloudDownload,
                        iconBg = MaterialTheme.colorScheme.surfaceContainerLow,
                        iconTint = MaterialTheme.colorScheme.onSurfaceVariant,
                        title = "导入/搜歌单",
                        subtitle = null,
                        onClick = onImportPlaylist,
                        modifier = Modifier.weight(1f)
                    )
                }
            }
        }

        // 4. DsoMusic "在线歌单" 2-column compact horizontal grid
        item {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = "在线歌单",
                    fontSize = 13.5.sp,
                    fontWeight = FontWeight.SemiBold,
                    color = MaterialTheme.colorScheme.onSurface
                )
                Spacer(Modifier.width(14.dp))
                Text(
                    text = "服务端",
                    fontSize = 12.5.sp,
                    fontWeight = if (mineOnlineMode == 0) FontWeight.SemiBold else FontWeight.Normal,
                    color = if (mineOnlineMode == 0) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier
                        .clip(RoundedCornerShape(6.dp))
                        .clickable { onSwitchOnlineMode(0) }
                        .padding(horizontal = 6.dp, vertical = 3.dp)
                )
                Text(
                    text = "账号",
                    fontSize = 12.5.sp,
                    fontWeight = if (mineOnlineMode == 1) FontWeight.SemiBold else FontWeight.Normal,
                    color = if (mineOnlineMode == 1) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier
                        .clip(RoundedCornerShape(6.dp))
                        .clickable { onSwitchOnlineMode(1) }
                        .padding(horizontal = 6.dp, vertical = 3.dp)
                )
                Spacer(Modifier.weight(1f))
                IconButton(
                    onClick = onRefreshOnline,
                    enabled = !onlineLoading,
                    modifier = Modifier.size(30.dp)
                ) {
                    Icon(
                        Icons.Filled.Refresh,
                        contentDescription = "刷新歌单",
                        tint = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.size(18.dp)
                    )
                }
            }
        }

        when {
            activeSite == null -> {
                item {
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(12.dp))
                            .background(MaterialTheme.colorScheme.surfaceContainerLow)
                            .clickable(onClick = onOpenSettings)
                            .padding(20.dp),
                        contentAlignment = Alignment.Center
                    ) {
                        Text(
                            text = "尚未配置 Music-DL 站点，点击前往设置",
                            fontSize = 13.sp,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }
            }
            onlineLoading -> {
                item {
                    Box(
                        modifier = Modifier.fillMaxWidth().padding(vertical = 24.dp),
                        contentAlignment = Alignment.Center
                    ) {
                        CircularProgressIndicator(modifier = Modifier.size(24.dp), strokeWidth = 2.dp)
                    }
                }
            }
            onlineError != null -> {
                item {
                    Row(
                        modifier = Modifier.fillMaxWidth().padding(vertical = 8.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Text(
                            text = onlineError,
                            fontSize = 12.5.sp,
                            color = MaterialTheme.colorScheme.error,
                            modifier = Modifier.weight(1f)
                        )
                        TextButton(onClick = onRefreshOnline) { Text("重试") }
                    }
                }
            }
            mineOnlineMode == 0 -> {
                if (serverCollections.isEmpty()) {
                    item {
                        Text(
                            text = "服务端暂无歌单，可点击上方「新建歌单」或去「首页」导入。",
                            fontSize = 12.5.sp,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                } else {
                    val rows = serverCollections.chunked(2)
                    items(rows) { pair ->
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(14.dp)
                        ) {
                            pair.forEach { col ->
                                DsoOnlinePlaylistTile(
                                    name = col.name,
                                    countText = if (col.trackCount > 0) "${col.trackCount} 首" else "服务端",
                                    coverUrl = MusicDlClient.resolveCoverUrl(context, col.cover, col.source),
                                    onClick = { onOpenCollection(col) },
                                    modifier = Modifier.weight(1f)
                                )
                            }
                            if (pair.size == 1) Spacer(Modifier.weight(1f))
                        }
                    }
                }
            }
            else -> {
                if (userCards.isEmpty()) {
                    item {
                        Text(
                            text = "暂无已登录账号歌单",
                            fontSize = 12.5.sp,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                } else {
                    val rows = userCards.chunked(2)
                    items(rows) { pair ->
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(14.dp)
                        ) {
                            pair.forEach { card ->
                                DsoOnlinePlaylistTile(
                                    name = card.name,
                                    countText = if (card.trackCount > 0) "${card.trackCount} 首" else MusicDlClient.sourceDisplayName(card.source),
                                    coverUrl = MusicDlClient.resolveCoverUrl(context, card.cover, card.source),
                                    onClick = { onOpenUserCard(card) },
                                    modifier = Modifier.weight(1f)
                                )
                            }
                            if (pair.size == 1) Spacer(Modifier.weight(1f))
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun DsoDiscoverHomePage(
    recommendTabs: List<MusicDlPlaylistSourceTab>,
    selectedSource: String,
    loading: Boolean,
    errorMsg: String?,
    savedSiteCount: Int,
    activeSiteName: String,
    quote: DsoQuote,
    onNextQuote: () -> Unit,
    onSelectSource: (String) -> Unit,
    onRefresh: () -> Unit,
    onOpenSiteSwitcher: () -> Unit,
    onOpenSettings: () -> Unit,
    onOpenCard: (MusicDlPlaylistCard) -> Unit,
) {
    val context = LocalContext.current
    val visibleCards = remember(recommendTabs, selectedSource) {
        if (selectedSource == "all") {
            MusicDlClient.interleavePlaylistTabs(recommendTabs)
        } else {
            recommendTabs.firstOrNull { it.source == selectedSource }?.playlists.orEmpty()
        }
    }
    val featuredRow = remember(visibleCards) { visibleCards.take(12) }
    val moreGrid = remember(visibleCards) { visibleCards.drop(12) }

    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(top = 8.dp, bottom = 104.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp)
    ) {
        // 1. "歌单推荐" header + platform filter
        item {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 18.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = "歌单推荐",
                        fontSize = 15.5.sp,
                        fontWeight = FontWeight.SemiBold,
                        color = MaterialTheme.colorScheme.onSurface
                    )
                    Spacer(Modifier.weight(1f))
                    if (savedSiteCount > 1) {
                        Text(
                            text = activeSiteName,
                            fontSize = 12.sp,
                            color = MaterialTheme.colorScheme.primary,
                            modifier = Modifier
                                .clip(RoundedCornerShape(8.dp))
                                .clickable(onClick = onOpenSiteSwitcher)
                                .padding(horizontal = 8.dp, vertical = 4.dp)
                        )
                    }
                    IconButton(
                        onClick = onRefresh,
                        enabled = !loading,
                        modifier = Modifier.size(30.dp)
                    ) {
                        Icon(
                            Icons.Filled.Refresh,
                            contentDescription = "刷新推荐",
                            tint = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.size(18.dp)
                        )
                    }
                }

                if (recommendTabs.size > 1) {
                    val total = remember(recommendTabs) { recommendTabs.sumOf { it.playlists.size } }
                    LazyRow(
                        contentPadding = PaddingValues(horizontal = 18.dp),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        item(key = "all") {
                            DsoPlatformPill(
                                label = "全部 $total",
                                selected = selectedSource == "all",
                                onClick = { onSelectSource("all") }
                            )
                        }
                        items(recommendTabs, key = { it.source }) { tab ->
                            val shortName = MusicDlClient.sourceDisplayName(tab.source)
                            DsoPlatformPill(
                                label = if (tab.playlists.isNotEmpty()) "$shortName ${tab.playlists.size}" else shortName,
                                selected = selectedSource == tab.source,
                                onClick = { onSelectSource(tab.source) }
                            )
                        }
                    }
                }
            }
        }

        // 2. DsoMusic horizontal recommended playlist strip
        when {
            loading -> {
                item {
                    Box(
                        modifier = Modifier.fillMaxWidth().height(150.dp),
                        contentAlignment = Alignment.Center
                    ) {
                        CircularProgressIndicator(modifier = Modifier.size(26.dp), strokeWidth = 2.dp)
                    }
                }
            }
            errorMsg != null -> {
                item {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 18.dp, vertical = 12.dp),
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Text(errorMsg, fontSize = 13.sp, color = MaterialTheme.colorScheme.error)
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            Button(onClick = onRefresh) { Text("重试") }
                            OutlinedButton(onClick = onOpenSettings) { Text("站点设置") }
                        }
                    }
                }
            }
            featuredRow.isEmpty() -> {
                item {
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 18.dp)
                            .clip(RoundedCornerShape(12.dp))
                            .background(MaterialTheme.colorScheme.surfaceContainerLow)
                            .clickable(onClick = onOpenSettings)
                            .padding(22.dp),
                        contentAlignment = Alignment.Center
                    ) {
                        Text(
                            text = "暂无推荐歌单，请先配置并登录 Music-DL 服务",
                            fontSize = 13.sp,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }
            }
            else -> {
                item {
                    LazyRow(
                        contentPadding = PaddingValues(horizontal = 18.dp),
                        horizontalArrangement = Arrangement.spacedBy(12.dp)
                    ) {
                        items(featuredRow, key = { "${it.source}:${it.id}" }) { card ->
                            DsoRecommendCard(
                                card = card,
                                coverUrl = MusicDlClient.resolveCoverUrl(context, card.cover, card.source),
                                onClick = { onOpenCard(card) },
                                modifier = Modifier.width(108.dp)
                            )
                        }
                    }
                }
            }
        }

        // 3. Exact DsoMusic "句子推荐" serene card
        item {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 18.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                Text(
                    text = "句子推荐",
                    fontSize = 15.5.sp,
                    fontWeight = FontWeight.SemiBold,
                    color = MaterialTheme.colorScheme.onSurface
                )
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(176.dp)
                        .clip(RoundedCornerShape(12.dp))
                        .background(MaterialTheme.colorScheme.surfaceContainerLow)
                        .clickable(onClick = onNextQuote)
                        .padding(horizontal = 24.dp, vertical = 18.dp)
                ) {
                    Text(
                        text = quote.text,
                        fontSize = 15.sp,
                        lineHeight = 25.sp,
                        color = MaterialTheme.colorScheme.onSurface,
                        textAlign = TextAlign.Center,
                        modifier = Modifier.align(Alignment.Center)
                    )
                    Column(modifier = Modifier.align(Alignment.BottomStart)) {
                        Text(
                            text = quote.author,
                            fontSize = 11.5.sp,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                        Text(
                            text = quote.source,
                            fontSize = 11.sp,
                            color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.8f)
                        )
                    }
                }
            }
        }

        // 4. More recommended playlists 3-column grid
        if (moreGrid.isNotEmpty()) {
            item {
                Text(
                    text = "更多歌单",
                    fontSize = 15.5.sp,
                    fontWeight = FontWeight.SemiBold,
                    color = MaterialTheme.colorScheme.onSurface,
                    modifier = Modifier.padding(horizontal = 18.dp)
                )
            }
            val gridRows = moreGrid.chunked(3)
            items(gridRows) { rowItems ->
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 18.dp),
                    horizontalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    rowItems.forEach { card ->
                        DsoRecommendCard(
                            card = card,
                            coverUrl = MusicDlClient.resolveCoverUrl(context, card.cover, card.source),
                            onClick = { onOpenCard(card) },
                            modifier = Modifier.weight(1f)
                        )
                    }
                    repeat(3 - rowItems.size) {
                        Spacer(Modifier.weight(1f))
                    }
                }
            }
        }
    }
}

@Composable
private fun DsoQuickTile(
    icon: ImageVector,
    iconBg: Color,
    iconTint: Color,
    title: String,
    subtitle: String?,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    Row(
        modifier = modifier
            .clip(RoundedCornerShape(12.dp))
            .clickable(onClick = onClick)
            .padding(vertical = 2.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        Box(
            modifier = Modifier
                .size(46.dp)
                .clip(RoundedCornerShape(12.dp))
                .background(iconBg),
            contentAlignment = Alignment.Center
        ) {
            Icon(
                imageVector = icon,
                contentDescription = title,
                tint = iconTint,
                modifier = Modifier.size(22.dp)
            )
        }
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = title,
                fontSize = 14.sp,
                fontWeight = FontWeight.Medium,
                color = MaterialTheme.colorScheme.onSurface,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
            if (!subtitle.isNullOrBlank()) {
                Text(
                    text = subtitle,
                    fontSize = 11.5.sp,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
        }
    }
}

@Composable
private fun DsoOnlinePlaylistTile(
    name: String,
    countText: String,
    coverUrl: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    Row(
        modifier = modifier
            .clip(RoundedCornerShape(10.dp))
            .clickable(onClick = onClick)
            .padding(vertical = 2.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        Box(
            modifier = Modifier
                .size(50.dp)
                .clip(RoundedCornerShape(10.dp))
                .background(MaterialTheme.colorScheme.surfaceContainerLow),
            contentAlignment = Alignment.Center
        ) {
            Icon(
                Icons.Filled.LibraryMusic,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.5f),
                modifier = Modifier.size(20.dp)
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
                fontSize = 13.5.sp,
                fontWeight = FontWeight.Medium,
                color = MaterialTheme.colorScheme.onSurface,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
            Spacer(Modifier.height(3.dp))
            Text(
                text = countText,
                fontSize = 11.5.sp,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }
    }
}

@Composable
private fun DsoPlatformPill(
    label: String,
    selected: Boolean,
    onClick: () -> Unit,
) {
    Surface(
        shape = RoundedCornerShape(16.dp),
        color = if (selected) {
            MaterialTheme.colorScheme.primaryContainer
        } else {
            MaterialTheme.colorScheme.surfaceContainerLow
        },
        modifier = Modifier
            .clip(RoundedCornerShape(16.dp))
            .clickable(onClick = onClick)
    ) {
        Text(
            text = label,
            fontSize = 12.sp,
            fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Normal,
            color = if (selected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp)
        )
    }
}

@Composable
private fun DsoRecommendCard(
    card: MusicDlPlaylistCard,
    coverUrl: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    Column(
        modifier = modifier
            .clip(RoundedCornerShape(10.dp))
            .clickable(onClick = onClick)
    ) {
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .aspectRatio(1f)
                .clip(RoundedCornerShape(10.dp))
                .background(MaterialTheme.colorScheme.surfaceContainerLow),
            contentAlignment = Alignment.Center
        ) {
            Icon(
                Icons.Filled.LibraryMusic,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.45f),
                modifier = Modifier.size(28.dp)
            )
            if (coverUrl.isNotBlank()) {
                AsyncImage(
                    model = coverUrl,
                    contentDescription = card.name,
                    contentScale = ContentScale.Crop,
                    modifier = Modifier.matchParentSize()
                )
            }
            if (card.trackCount > 0) {
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(28.dp)
                        .align(Alignment.BottomCenter)
                        .background(
                            Brush.verticalGradient(
                                listOf(Color.Transparent, Color.Black.copy(alpha = 0.45f))
                            )
                        )
                )
                Text(
                    text = "${card.trackCount}首",
                    fontSize = 10.sp,
                    color = Color.White,
                    modifier = Modifier
                        .align(Alignment.BottomStart)
                        .padding(horizontal = 6.dp, vertical = 4.dp)
                )
            }
            Surface(
                shape = RoundedCornerShape(6.dp),
                color = Color.Black.copy(alpha = 0.38f),
                modifier = Modifier
                    .align(Alignment.TopEnd)
                    .padding(5.dp)
            ) {
                Text(
                    text = MusicDlClient.sourceDisplayName(card.source),
                    fontSize = 9.5.sp,
                    color = Color.White,
                    modifier = Modifier.padding(horizontal = 5.dp, vertical = 1.dp)
                )
            }
        }
        Spacer(Modifier.height(6.dp))
        Text(
            text = card.name,
            fontSize = 12.5.sp,
            lineHeight = 16.5.sp,
            color = MaterialTheme.colorScheme.onSurface,
            maxLines = 2,
            minLines = 2,
            overflow = TextOverflow.Ellipsis
        )
    }
}

@Composable
private fun DsoSubPageContainer(
    subPage: DsoSubPage,
    activity: MainActivity,
    localSongs: List<MediaItem>,
    localPlaylists: List<Playlist>,
    favorites: List<MusicDlSong>,
    favKeys: Set<String>,
    savedTracks: Map<String, String>,
    downloadingKeys: Set<String>,
    onBack: () -> Unit,
    onOpenLocalPlaylist: (Playlist) -> Unit,
    onAddToPlaylist: (MusicDlSong) -> Unit,
    onSaveSong: (MusicDlSong) -> Unit,
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()

    fun playLocalList(items: List<MediaItem>, index: Int, title: String, shuffle: Boolean = false) {
        val controller = activity.getPlayer()
        if (controller == null) {
            Toast.makeText(context, "播放器服务尚未就绪", Toast.LENGTH_SHORT).show()
            return
        }
        if (items.isEmpty()) return
        controller.setMediaItemsWithTitle(
            items,
            index.coerceIn(0, items.lastIndex),
            title,
            shuffleEnabled = shuffle
        )
        controller.prepare()
        controller.play()
    }

    Column(modifier = Modifier.fillMaxSize().statusBarsPadding()) {
        when (subPage) {
            is DsoSubPage.LocalSongs -> {
                DsoSubTopBar(
                    title = "本地音乐 (${localSongs.size})",
                    onBack = onBack,
                    trailing = {
                        if (localSongs.isNotEmpty()) {
                            IconButton(onClick = { playLocalList(localSongs, 0, "本地音乐", shuffle = true) }) {
                                Icon(Icons.Filled.Shuffle, contentDescription = "随机播放", modifier = Modifier.size(20.dp))
                            }
                            TextButton(onClick = { playLocalList(localSongs, 0, "本地音乐") }) {
                                Text("全部播放")
                            }
                        }
                    }
                )
                HorizontalDivider(thickness = 0.5.dp, color = MaterialTheme.colorScheme.outlineVariant)
                if (localSongs.isEmpty()) {
                    Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                        Text("本地暂无音频文件", color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                } else {
                    LazyColumn(
                        modifier = Modifier.fillMaxSize(),
                        contentPadding = PaddingValues(bottom = 104.dp)
                    ) {
                        itemsIndexed(localSongs, key = { idx, item -> "${item.mediaId}_$idx" }) { idx, item ->
                            DsoLocalSongRow(
                                item = item,
                                onClick = { playLocalList(localSongs, idx, "本地音乐") }
                            )
                            MusicDlInsetDivider()
                        }
                    }
                }
            }

            is DsoSubPage.Downloads -> {
                DsoSubTopBar(title = "下载管理", onBack = onBack)
                HorizontalDivider(thickness = 0.5.dp, color = MaterialTheme.colorScheme.outlineVariant)
                DownloadsManagerScreen(activity = activity)
            }

            is DsoSubPage.Favorites -> {
                DsoSubTopBar(
                    title = "我的收藏 (${favorites.size})",
                    onBack = onBack,
                    trailing = {
                        if (favorites.isNotEmpty()) {
                            TextButton(onClick = {
                                MusicDlPlaybackHelper.playSongs(activity, favorites, 0, "我的收藏")
                            }) {
                                Text("全部播放")
                            }
                        }
                    }
                )
                HorizontalDivider(thickness = 0.5.dp, color = MaterialTheme.colorScheme.outlineVariant)
                if (favorites.isEmpty()) {
                    Box(Modifier.fillMaxSize().padding(24.dp), contentAlignment = Alignment.Center) {
                        Text("还没有收藏歌曲，在搜索、歌单或播放页点心形即可收藏。", color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                } else {
                    LazyColumn(
                        modifier = Modifier.fillMaxSize(),
                        contentPadding = PaddingValues(bottom = 104.dp)
                    ) {
                        itemsIndexed(favorites, key = { _, s -> s.uniqueKey }) { idx, song ->
                            MusicDlSongRow(
                                song = song,
                                isFavorite = true,
                                isSaved = savedTracks.containsKey(song.uniqueKey),
                                isDownloading = downloadingKeys.contains(song.uniqueKey),
                                onPlay = { MusicDlPlaybackHelper.playSongs(activity, favorites, idx, "我的收藏") },
                                onToggleFavorite = {
                                    MusicDlLocalStore.toggleFavorite(context, song)
                                    Toast.makeText(context, "已取消收藏：${song.name}", Toast.LENGTH_SHORT).show()
                                },
                                onAddToPlaylist = { onAddToPlaylist(song) },
                                onSaveLocal = { onSaveSong(song) },
                            )
                            MusicDlInsetDivider()
                        }
                    }
                }
            }

            is DsoSubPage.LocalPlaylists -> {
                DsoSubTopBar(title = "本地歌单 (${localPlaylists.size})", onBack = onBack)
                HorizontalDivider(thickness = 0.5.dp, color = MaterialTheme.colorScheme.outlineVariant)
                if (localPlaylists.isEmpty()) {
                    Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                        Text("暂无本地歌单", color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                } else {
                    LazyColumn(
                        modifier = Modifier.fillMaxSize(),
                        contentPadding = PaddingValues(horizontal = 16.dp, vertical = 8.dp)
                    ) {
                        items(localPlaylists, key = { it.id ?: it.hashCode().toLong() }) { pl ->
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clip(RoundedCornerShape(10.dp))
                                    .clickable { onOpenLocalPlaylist(pl) }
                                    .padding(vertical = 10.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(12.dp)
                            ) {
                                Box(
                                    modifier = Modifier
                                        .size(48.dp)
                                        .clip(RoundedCornerShape(10.dp))
                                        .background(MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.7f)),
                                    contentAlignment = Alignment.Center
                                ) {
                                    Icon(Icons.AutoMirrored.Filled.QueueMusic, contentDescription = null, tint = MaterialTheme.colorScheme.primary)
                                }
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(
                                        text = pl.title ?: "未命名歌单",
                                        fontSize = 15.sp,
                                        fontWeight = FontWeight.Medium
                                    )
                                    Text(
                                        text = "${pl.songList.size} 首",
                                        fontSize = 12.sp,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant
                                    )
                                }
                            }
                            MusicDlInsetDivider(startPaddingDp = 60)
                        }
                        item { Spacer(Modifier.height(104.dp)) }
                    }
                }
            }

            is DsoSubPage.LocalPlaylistDetail -> {
                val pl = subPage.playlist
                DsoSubTopBar(
                    title = pl.title ?: "播放列表",
                    onBack = onBack,
                    trailing = {
                        if (pl.songList.isNotEmpty()) {
                            TextButton(onClick = { playLocalList(pl.songList, 0, pl.title ?: "播放列表") }) {
                                Text("播放全部")
                            }
                        }
                    }
                )
                HorizontalDivider(thickness = 0.5.dp, color = MaterialTheme.colorScheme.outlineVariant)
                LazyColumn(
                    modifier = Modifier.fillMaxSize(),
                    contentPadding = PaddingValues(bottom = 104.dp)
                ) {
                    itemsIndexed(pl.songList, key = { idx, item -> "${item.mediaId}_$idx" }) { idx, item ->
                        DsoLocalSongRow(
                            item = item,
                            onClick = { playLocalList(pl.songList, idx, pl.title ?: "播放列表") }
                        )
                        MusicDlInsetDivider()
                    }
                }
            }

            is DsoSubPage.OnlinePlaylistDetail -> {
                // DsoMusic clean playlist detail hero header
                Surface(color = MaterialTheme.colorScheme.surfaceContainerLow, modifier = Modifier.fillMaxWidth()) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(start = 4.dp, end = 12.dp, top = 8.dp, bottom = 10.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        IconButton(onClick = onBack) {
                            Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "返回")
                        }
                        Box(
                            modifier = Modifier
                                .size(54.dp)
                                .clip(RoundedCornerShape(10.dp))
                                .background(MaterialTheme.colorScheme.surfaceContainerHigh),
                            contentAlignment = Alignment.Center
                        ) {
                            Icon(
                                Icons.Filled.LibraryMusic,
                                contentDescription = null,
                                tint = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.5f),
                                modifier = Modifier.size(22.dp)
                            )
                            if (subPage.coverUrl.isNotBlank()) {
                                AsyncImage(
                                    model = subPage.coverUrl,
                                    contentDescription = subPage.title,
                                    contentScale = ContentScale.Crop,
                                    modifier = Modifier.matchParentSize()
                                )
                            }
                        }
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = subPage.title,
                                fontSize = 15.sp,
                                fontWeight = FontWeight.SemiBold,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                            Spacer(Modifier.height(2.dp))
                            Text(
                                text = subPage.subtitle,
                                fontSize = 12.sp,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                        subPage.importCard?.let { card ->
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
                            enabled = subPage.songs.isNotEmpty(),
                            onClick = {
                                val quality = MusicDlPrefs.getDownloadQuality(context)
                                val missing = subPage.songs.filterNot { savedTracks.containsKey(it.uniqueKey) }
                                if (missing.isEmpty()) {
                                    Toast.makeText(context, "歌单曲目均已保存到本地", Toast.LENGTH_SHORT).show()
                                } else {
                                    Toast.makeText(context, "已加入队列：保存 ${missing.size} 首到本地", Toast.LENGTH_SHORT).show()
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
                            onClick = { MusicDlPlaybackHelper.playSongs(activity, subPage.songs, 0, subPage.title) },
                            enabled = subPage.songs.isNotEmpty(),
                            shape = RoundedCornerShape(20.dp),
                            contentPadding = PaddingValues(horizontal = 14.dp, vertical = 6.dp)
                        ) {
                            Icon(Icons.Filled.PlayArrow, contentDescription = null, modifier = Modifier.size(18.dp))
                            Spacer(Modifier.width(2.dp))
                            Text("播放", fontSize = 13.sp)
                        }
                    }
                }
                HorizontalDivider(thickness = 0.5.dp, color = MaterialTheme.colorScheme.outlineVariant)
                LazyColumn(
                    modifier = Modifier.fillMaxSize(),
                    contentPadding = PaddingValues(bottom = 104.dp)
                ) {
                    itemsIndexed(subPage.songs, key = { idx, s -> "${s.uniqueKey}_$idx" }) { idx, song ->
                        MusicDlSongRow(
                            song = song,
                            isFavorite = favKeys.contains(song.uniqueKey),
                            isSaved = savedTracks.containsKey(song.uniqueKey),
                            isDownloading = downloadingKeys.contains(song.uniqueKey),
                            onPlay = { MusicDlPlaybackHelper.playSongs(activity, subPage.songs, idx, subPage.title) },
                            onToggleFavorite = {
                                val nowFav = MusicDlLocalStore.toggleFavorite(context, song)
                                Toast.makeText(
                                    context,
                                    if (nowFav) "已收藏：${song.name}" else "已取消收藏：${song.name}",
                                    Toast.LENGTH_SHORT
                                ).show()
                            },
                            onAddToPlaylist = { onAddToPlaylist(song) },
                            onSaveLocal = { onSaveSong(song) },
                        )
                        MusicDlInsetDivider()
                    }
                }
            }
        }
    }
}

@Composable
private fun DsoSubTopBar(
    title: String,
    onBack: () -> Unit,
    trailing: @Composable () -> Unit = {},
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .height(52.dp)
            .padding(horizontal = 6.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        IconButton(onClick = onBack) {
            Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "返回")
        }
        Text(
            text = title,
            fontSize = 16.sp,
            fontWeight = FontWeight.SemiBold,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.weight(1f)
        )
        trailing()
    }
}

@Composable
private fun DsoLocalSongRow(
    item: MediaItem,
    onClick: () -> Unit,
) {
    val meta = item.mediaMetadata
    val title = meta.title?.toString().orEmpty().ifBlank { "未知歌曲" }
    val artist = meta.artist?.toString().orEmpty().ifBlank { "未知歌手" }
    val album = meta.albumTitle?.toString().orEmpty()
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clickable(onClick = onClick)
            .padding(horizontal = 16.dp, vertical = 9.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Box(
            modifier = Modifier
                .size(46.dp)
                .clip(RoundedCornerShape(10.dp))
                .background(MaterialTheme.colorScheme.surfaceContainerLow),
            contentAlignment = Alignment.Center
        ) {
            Icon(
                Icons.Filled.MusicNote,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.55f),
                modifier = Modifier.size(20.dp)
            )
            meta.artworkUri?.let { uri ->
                AsyncImage(
                    model = uri,
                    contentDescription = title,
                    contentScale = ContentScale.Crop,
                    modifier = Modifier.matchParentSize()
                )
            }
        }
        Spacer(Modifier.width(12.dp))
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = title,
                fontSize = 15.sp,
                fontWeight = FontWeight.Medium,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
            Spacer(Modifier.height(2.dp))
            Text(
                text = if (album.isNotBlank()) "$artist · $album" else artist,
                fontSize = 12.sp,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }
    }
}
