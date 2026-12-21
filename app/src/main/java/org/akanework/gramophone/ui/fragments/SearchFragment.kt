/*
 *     Copyright (C) 2024 Akane Foundation
 *
 *     Gramophone is free software: you can redistribute it and/or modify
 *     it under the terms of the GNU General Public License as published by
 *     the Free Software Foundation, either version 3 of the License, or
 *     (at your option) any later version.
 *
 *     Gramophone is distributed in the hope that it will be useful,
 *     but WITHOUT ANY WARRANTY; without even the implied warranty of
 *     MERCHANTABILITY or FITNESS FOR A PARTICULAR PURPOSE.  See the
 *     GNU General Public License for more details.
 *
 *     You should have received a copy of the GNU General Public License
 *     along with this program.  If not, see <https://www.gnu.org/licenses/>.
 */

package org.akanework.gramophone.ui.fragments

import android.content.Intent
import android.os.Bundle
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.widget.Button
import android.widget.EditText
import android.widget.LinearLayout
import android.widget.Toast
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
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.CloudQueue
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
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
import androidx.compose.ui.platform.ComposeView
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.ViewCompositionStrategy
import androidx.compose.ui.unit.dp
import androidx.core.widget.addTextChangedListener
import androidx.lifecycle.lifecycleScope
import androidx.recyclerview.widget.LinearLayoutManager
import com.google.android.material.appbar.AppBarLayout
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.launch
import org.akanework.gramophone.R
import org.akanework.gramophone.logic.closeKeyboard
import org.akanework.gramophone.logic.enableEdgeToEdgePaddingListener
import org.akanework.gramophone.logic.showKeyboard
import org.akanework.gramophone.logic.ui.MyRecyclerView
import org.akanework.gramophone.musicdl.AddToCollectionDialog
import org.akanework.gramophone.musicdl.DownloadQualityDialog
import org.akanework.gramophone.musicdl.MusicDlClient
import org.akanework.gramophone.musicdl.MusicDlLocalStore
import org.akanework.gramophone.musicdl.MusicDlPlaybackHelper
import org.akanework.gramophone.musicdl.MusicDlPrefs
import org.akanework.gramophone.musicdl.MusicDlSettingsActivity
import org.akanework.gramophone.musicdl.MusicDlSong
import org.akanework.gramophone.musicdl.MusicDlSongRow
import org.akanework.gramophone.ui.GramophoneTheme
import org.akanework.gramophone.ui.adapters.SongAdapter
import org.akanework.gramophone.ui.adapters.Sorter

/**
 * SearchFragment:
 *   A fragment that contains a search bar which browses
 * the library finding items matching user input, and falls back
 * to the configured music-dl server when local results are missing.
 */
class SearchFragment : BaseFragment(true) {
    private lateinit var editText: EditText
    private lateinit var qTitle: Flow<String>

    override fun onCreateView(
        inflater: LayoutInflater,
        container: ViewGroup?,
        savedInstanceState: Bundle?,
    ): View? {
        val rootView = inflater.inflate(R.layout.fragment_search, container, false)
        val appBarLayout = rootView.findViewById<AppBarLayout>(R.id.appbarlayout)
        appBarLayout.enableEdgeToEdgePaddingListener()
        editText = rootView.findViewById(R.id.edit_text)
        val recyclerView = rootView.findViewById<MyRecyclerView>(R.id.recyclerview)
        val composeView = rootView.findViewById<ComposeView>(R.id.musicdl_search_container)
        val searchTextFlow = MutableStateFlow(arguments?.getString("query", "") ?: "")
        val localCountFlow = MutableStateFlow(0)
        qTitle = searchTextFlow.map { requireContext().getString(R.string.search_query, it) }

        val filteredFlow = mainActivity.reader.songListFlow.combine(searchTextFlow.map {
            it.trim()
        }) { list, text ->
            val filtered = if (text.isEmpty()) {
                list
            } else {
                list.filter {
                    val isMatchingTitle =
                        it.mediaMetadata.title?.contains(text, true) == true
                    val isMatchingAlbum =
                        it.mediaMetadata.albumTitle?.contains(text, true) == true
                    val isMatchingArtist =
                        it.mediaMetadata.artist?.contains(text, true) == true
                    isMatchingTitle || isMatchingAlbum || isMatchingArtist
                }
            }
            localCountFlow.value = filtered.size
            filtered
        }

        val songAdapter =
            SongAdapter(
                this, qTitle, filteredFlow,
                isSubFragment = R.id.search, allowDiffUtils = true,
                rawOrderExposed = Sorter.Type.ByTitleAscending
            )
        val returnButton = rootView.findViewById<Button>(R.id.return_button)

        recyclerView.enableEdgeToEdgePaddingListener(ime = true)
        recyclerView.setAppBar(appBarLayout)
        recyclerView.layoutManager = LinearLayoutManager(activity)
        recyclerView.adapter = songAdapter.concatAdapter
        recyclerView.fastScroll(songAdapter, songAdapter.itemHeightHelper)

        editText.setText(searchTextFlow.value)
        editText.addTextChangedListener { rawText ->
            searchTextFlow.value = rawText?.toString() ?: ""
        }

        returnButton.setOnClickListener {
            requireActivity().supportFragmentManager.popBackStack()
        }

        MusicDlLocalStore.ensureInitialized(requireContext())

        composeView.setViewCompositionStrategy(ViewCompositionStrategy.DisposeOnViewTreeLifecycleDestroyed)
        composeView.setContent {
            GramophoneTheme(pureDark = false) {
                val query by searchTextFlow.collectAsState()
                val localCount by localCountFlow.collectAsState()
                val trimmed = query.trim()
                val expandOnline = trimmed.isNotEmpty() && localCount == 0

                LaunchedEffect(expandOnline) {
                    val rvParams = recyclerView.layoutParams as LinearLayout.LayoutParams
                    val cvParams = composeView.layoutParams as LinearLayout.LayoutParams
                    if (expandOnline) {
                        recyclerView.visibility = View.GONE
                        rvParams.weight = 0f
                        cvParams.height = 0
                        cvParams.weight = 1f
                    } else {
                        recyclerView.visibility = View.VISIBLE
                        rvParams.weight = 1f
                        cvParams.height = LinearLayout.LayoutParams.WRAP_CONTENT
                        cvParams.weight = 0f
                    }
                    recyclerView.layoutParams = rvParams
                    composeView.layoutParams = cvParams
                }

                MusicDlSearchFallbackPanel(
                    query = trimmed,
                    localCount = localCount,
                    onPlaySongs = { songs, idx ->
                        requireActivity().closeKeyboard(editText)
                        MusicDlPlaybackHelper.playSongs(mainActivity, songs, idx, "搜索: $trimmed")
                    },
                    onSaveSong = { scope, song, quality ->
                        MusicDlPlaybackHelper.saveSongWithToast(mainActivity, scope, song, quality)
                    },
                    onOpenSettings = {
                        startActivity(Intent(requireContext(), MusicDlSettingsActivity::class.java))
                    },
                    onForceExpand = { expand ->
                        val rvParams = recyclerView.layoutParams as LinearLayout.LayoutParams
                        val cvParams = composeView.layoutParams as LinearLayout.LayoutParams
                        if (expand) {
                            recyclerView.visibility = View.GONE
                            rvParams.weight = 0f
                            cvParams.height = 0
                            cvParams.weight = 1f
                        } else {
                            recyclerView.visibility = View.VISIBLE
                            rvParams.weight = 1f
                            cvParams.height = LinearLayout.LayoutParams.WRAP_CONTENT
                            cvParams.weight = 0f
                        }
                        recyclerView.layoutParams = rvParams
                        composeView.layoutParams = cvParams
                    }
                )
            }
        }

        return rootView
    }

    override fun onPause() {
        if (!isHidden) {
            requireActivity().closeKeyboard(editText)
        }
        super.onPause()
    }

    override fun onResume() {
        super.onResume()
        if (!isHidden && !mainActivity.playerBottomSheet.visibleAndExpanded) {
            requireActivity().showKeyboard(editText)
        } else {
            editText.clearFocus()
        }
    }

    override fun onHiddenChanged(hidden: Boolean) {
        if (hidden) {
            requireActivity().closeKeyboard(editText)
            super.onHiddenChanged(true)
        } else {
            super.onHiddenChanged(false)
            requireActivity().showKeyboard(editText)
        }
    }

    override fun onDestroyView() {
        super.onDestroyView()
        viewLifecycleOwner.lifecycleScope.cancel()
    }
}

@Composable
private fun MusicDlSearchFallbackPanel(
    query: String,
    localCount: Int,
    onPlaySongs: (List<MusicDlSong>, Int) -> Unit,
    onSaveSong: (kotlinx.coroutines.CoroutineScope, MusicDlSong, String) -> Unit,
    onOpenSettings: () -> Unit,
    onForceExpand: (Boolean) -> Unit,
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val favorites by MusicDlLocalStore.favorites.collectAsState()
    val savedTracks by MusicDlLocalStore.savedTracks.collectAsState()
    val downloadingKeys by MusicDlLocalStore.downloadingKeys.collectAsState()

    val favKeys = remember(favorites) { favorites.map { it.uniqueKey }.toSet() }

    var manualMode by remember { mutableStateOf(false) }
    var loading by remember { mutableStateOf(false) }
    var results by remember { mutableStateOf<List<MusicDlSong>>(emptyList()) }
    var selectedSource by remember { mutableStateOf<String?>(null) }
    var errorMsg by remember { mutableStateOf<String?>(null) }
    var lastSearchedQuery by remember { mutableStateOf("") }
    var songForPlaylist by remember { mutableStateOf<MusicDlSong?>(null) }
    var songForQuality by remember { mutableStateOf<MusicDlSong?>(null) }

    val configured = MusicDlPrefs.isConfigured(context)
    val autoFallback = MusicDlPrefs.isAutoFallbackEnabled(context)

    fun triggerSearch(q: String) {
        if (q.isBlank()) return
        loading = true
        errorMsg = null
        lastSearchedQuery = q
        scope.launch {
            MusicDlClient.searchSongs(context, q)
                .onSuccess { list ->
                    results = list
                    selectedSource = null
                    if (list.isEmpty()) errorMsg = "music-dl 未找到相关歌曲"
                }
                .onFailure { err ->
                    results = emptyList()
                    errorMsg = err.message ?: "请求 music-dl 失败"
                }
            loading = false
        }
    }

    // Reset manual expansion when query changes
    LaunchedEffect(query) {
        if (query != lastSearchedQuery) {
            manualMode = false
            results = emptyList()
            errorMsg = null
        }
        if (query.isNotBlank() && localCount == 0 && configured && autoFallback) {
            delay(500)
            triggerSearch(query)
        }
    }

    LaunchedEffect(manualMode, localCount, query) {
        if (query.isNotBlank() && localCount > 0) {
            onForceExpand(manualMode)
        }
    }

    if (query.isBlank()) return

    val showFullOnlinePanel = localCount == 0 || manualMode

    if (!showFullOnlinePanel) {
        // Compact bar at bottom when local results exist
        Surface(
            tonalElevation = 2.dp,
            modifier = Modifier.fillMaxWidth()
        ) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp, vertical = 8.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Text(
                    text = "本地找到 $localCount 首",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                OutlinedButton(
                    onClick = {
                        if (!configured) {
                            onOpenSettings()
                        } else {
                            manualMode = true
                            triggerSearch(query)
                        }
                    }
                ) {
                    Icon(Icons.Filled.CloudQueue, contentDescription = null, modifier = Modifier.size(16.dp))
                    Spacer(Modifier.size(6.dp))
                    Text("在 music-dl 中搜“$query”")
                }
            }
        }
        return
    }

    Column(modifier = Modifier.fillMaxSize()) {
        Surface(tonalElevation = 2.dp, modifier = Modifier.fillMaxWidth()) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp, vertical = 10.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Icon(
                        Icons.Filled.CloudQueue,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.primary,
                        modifier = Modifier.size(20.dp)
                    )
                    Text(
                        text = if (localCount == 0) "本地无结果 · music-dl 在线搜索" else "music-dl 在线搜索",
                        style = MaterialTheme.typography.titleSmall
                    )
                }
                Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                    if (localCount > 0 && manualMode) {
                        TextButton(onClick = { manualMode = false }) {
                            Text("看本地($localCount)")
                        }
                    }
                    TextButton(onClick = { triggerSearch(query) }, enabled = !loading && configured) {
                        Text("重试")
                    }
                }
            }
        }
        HorizontalDivider()

        when {
            !configured -> {
                Box(
                    modifier = Modifier.fillMaxSize().padding(24.dp),
                    contentAlignment = Alignment.Center
                ) {
                    Column(
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.spacedBy(12.dp)
                    ) {
                        Text("尚未配置 music-dl 服务器地址", style = MaterialTheme.typography.titleMedium)
                        Text(
                            "请先填写你部署的 music-dl 服务器地址，即可在本地搜不到时自动在线听歌、收藏并保存到本地。",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                        Button(onClick = onOpenSettings) {
                            Icon(Icons.Filled.Settings, contentDescription = null, modifier = Modifier.size(18.dp))
                            Spacer(Modifier.size(6.dp))
                            Text("配置 music-dl 服务")
                        }
                    }
                }
            }
            loading -> {
                Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                    Column(
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.spacedBy(12.dp)
                    ) {
                        CircularProgressIndicator()
                        Text("正在从 music-dl 搜索“$query”...", style = MaterialTheme.typography.bodyMedium)
                    }
                }
            }
            errorMsg != null && results.isEmpty() -> {
                Box(modifier = Modifier.fillMaxSize().padding(24.dp), contentAlignment = Alignment.Center) {
                    Column(
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        Text(errorMsg!!, color = MaterialTheme.colorScheme.error)
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            Button(onClick = { triggerSearch(query) }) { Text("重新搜索") }
                            OutlinedButton(onClick = onOpenSettings) { Text("检查服务器设置") }
                        }
                    }
                }
            }
            results.isEmpty() -> {
                Box(modifier = Modifier.fillMaxSize().padding(24.dp), contentAlignment = Alignment.Center) {
                    Button(onClick = { triggerSearch(query) }) {
                        Icon(Icons.Filled.CloudQueue, contentDescription = null)
                        Spacer(Modifier.size(6.dp))
                        Text("调用 music-dl 搜索“$query”")
                    }
                }
            }
            else -> {
                val sourceCounts = remember(results) {
                    results.groupingBy { it.source }.eachCount()
                }
                val visibleResults = remember(results, selectedSource) {
                    if (selectedSource == null) results
                    else results.filter { it.source == selectedSource }
                }
                if (sourceCounts.size > 1) {
                    LazyRow(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 12.dp, vertical = 6.dp),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        item {
                            FilterChip(
                                selected = selectedSource == null,
                                onClick = { selectedSource = null },
                                label = { Text("全部(${results.size})") }
                            )
                        }
                        items(sourceCounts.entries.toList(), key = { it.key }) { (src, cnt) ->
                            FilterChip(
                                selected = selectedSource == src,
                                onClick = { selectedSource = if (selectedSource == src) null else src },
                                label = { Text("$src($cnt)") }
                            )
                        }
                    }
                    HorizontalDivider()
                }
                LazyColumn(modifier = Modifier.fillMaxSize()) {
                    itemsIndexed(visibleResults, key = { idx, s -> "${s.uniqueKey}_$idx" }) { index, song ->
                        MusicDlSongRow(
                            song = song,
                            isFavorite = favKeys.contains(song.uniqueKey),
                            isSaved = savedTracks.containsKey(song.uniqueKey),
                            isDownloading = downloadingKeys.contains(song.uniqueKey),
                            onPlay = { onPlaySongs(visibleResults, index) },
                            onToggleFavorite = {
                                val nowFav = MusicDlLocalStore.toggleFavorite(context, song)
                                Toast.makeText(
                                    context,
                                    if (nowFav) "已收藏：${song.name}" else "已取消收藏：${song.name}",
                                    Toast.LENGTH_SHORT
                                ).show()
                            },
                            onAddToPlaylist = { songForPlaylist = song },
                            onSaveLocal = {
                                if (MusicDlPrefs.isAskQualityOnSave(context)) {
                                    songForQuality = song
                                } else {
                                    onSaveSong(scope, song, MusicDlPrefs.getDownloadQuality(context))
                                }
                            },
                        )
                        HorizontalDivider()
                    }
                    item { Spacer(Modifier.height(96.dp)) }
                }
            }
        }
    }

    songForPlaylist?.let { target ->
        AddToCollectionDialog(
            song = target,
            onDismiss = { songForPlaylist = null }
        )
    }

    songForQuality?.let { target ->
        DownloadQualityDialog(
            song = target,
            onDismiss = { songForQuality = null },
            onSelectQuality = { quality ->
                songForQuality = null
                onSaveSong(scope, target, quality)
            }
        )
    }
}
