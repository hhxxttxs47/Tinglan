package org.akanework.gramophone.musicdl

import org.junit.Assert.assertEquals
import org.junit.Test

class MusicDlClientParserTest {
    @Test
    fun parseSongsFromHtml_extractsAllFields() {
        val html = """
            <ul class="result-list">
              <li class="song-card"
                  data-id="12345"
                  data-source="netease"
                  data-album-id="999"
                  data-album="范特西"
                  data-duration="269"
                  data-name="晴天"
                  data-artist="周杰伦"
                  data-cover="https://example.com/cover.jpg"
                  data-sort-size="10.2MB"
                  data-sort-bitrate="320k"
                  data-extra='{"songmid":"abc"}'>
              </li>
            </ul>
        """.trimIndent()

        val songs = MusicDlClient.parseSongsFromHtml(html)
        assertEquals(1, songs.size)
        val s = songs[0]
        assertEquals("12345", s.id)
        assertEquals("netease", s.source)
        assertEquals("晴天", s.name)
        assertEquals("周杰伦", s.artist)
        assertEquals("范特西", s.album)
        assertEquals(269, s.durationSec)
        assertEquals("4:29", s.formattedDuration)
        assertEquals("""{"songmid":"abc"}""", s.extraJson)
    }

    @Test
    fun parsePlaylistsFromHtml_extractsCardMetadata() {
        val html = """
            <div class="playlist-grid-container">
              <div class="playlist-card">
                <div class="playlist-cover"><img src="https://example.com/pl.jpg" /></div>
                <div class="playlist-meta">
                  <div class="playlist-title">华语经典</div>
                  <div class="playlist-author">音乐达人</div>
                  <div class="playlist-count">共 42 首</div>
                  <button class="container-download-button"
                          data-container-kind="playlist"
                          data-playlist-name="华语经典"
                          data-container-id="pl_888"
                          data-container-source="qq"
                          data-container-link="https://y.qq.com/n/ryqq/playlist/pl_888"
                          data-creator="音乐达人"></button>
                </div>
              </div>
            </div>
        """.trimIndent()

        val cards = MusicDlClient.parsePlaylistsFromHtml(html)
        assertEquals(1, cards.size)
        val c = cards[0]
        assertEquals("pl_888", c.id)
        assertEquals("qq", c.source)
        assertEquals("华语经典", c.name)
        assertEquals("音乐达人", c.creator)
        assertEquals(42, c.trackCount)
        assertEquals("https://example.com/pl.jpg", c.cover)
    }

    @Test
    fun parseSetCookieHeaders_keepsValidCookiesAndIgnoresDeletions() {
        val headers = listOf(
            "auth_session=abc.123; Path=/; HttpOnly; Secure; SameSite=Lax",
            "music_dl_session=xyz.456; Path=/music; Max-Age=604800",
            "expired_cookie=; Path=/; Max-Age=0",
        )
        val parsed = MusicDlClient.parseSetCookieHeaders(headers)
        assertEquals(2, parsed.size)
        assertEquals("abc.123", parsed["auth_session"])
        assertEquals("xyz.456", parsed["music_dl_session"])
    }

    @Test
    fun parsePlaylistSourceTabsFromHtml_extractsAllFourPlatformsAndInterleaves() {
        val html = """
            <section class="category-panel playlist-tabs-panel" data-tabs-id="recommend">
              <div class="category-source-tabs" role="tablist">
                <button class="category-source-tab is-active" data-target="playlist-tabs-recommend-netease">
                  <span class="category-source-tab-name">网易云音乐</span>
                  <span class="category-source-tab-count">2</span>
                </button>
                <button class="category-source-tab" data-target="playlist-tabs-recommend-qq">
                  <span class="category-source-tab-name">QQ音乐</span>
                  <span class="category-source-tab-count">1</span>
                </button>
                <button class="category-source-tab" data-target="playlist-tabs-recommend-kugou">
                  <span class="category-source-tab-name">酷狗音乐</span>
                  <span class="category-source-tab-count">1</span>
                </button>
                <button class="category-source-tab" data-target="playlist-tabs-recommend-kuwo">
                  <span class="category-source-tab-name">酷我音乐</span>
                  <span class="category-source-tab-count">0</span>
                </button>
              </div>
              <div class="category-source-panels">
                <div class="category-source-panel is-active" id="playlist-tabs-recommend-netease">
                  <div class="playlist-card">
                    <div class="playlist-title">网易云推荐1</div>
                    <button data-external-id="n1" data-source="netease" data-name="网易云推荐1" data-track-count="30"></button>
                  </div>
                  <div class="playlist-card">
                    <div class="playlist-title">网易云推荐2</div>
                    <button data-external-id="n2" data-source="netease" data-name="网易云推荐2" data-track-count="20"></button>
                  </div>
                </div>
                <div class="category-source-panel" id="playlist-tabs-recommend-qq">
                  <div class="playlist-card">
                    <div class="playlist-title">QQ推荐1</div>
                    <button data-external-id="q1" data-source="qq" data-name="QQ推荐1" data-track-count="50"></button>
                  </div>
                </div>
                <div class="category-source-panel" id="playlist-tabs-recommend-kugou">
                  <div class="playlist-card">
                    <div class="playlist-title">酷狗推荐1</div>
                    <button data-external-id="k1" data-source="kugou" data-name="酷狗推荐1" data-track-count="18"></button>
                  </div>
                </div>
                <div class="category-source-panel" id="playlist-tabs-recommend-kuwo">
                  <div class="category-source-empty error">暂时无法获取</div>
                </div>
              </div>
            </section>
        """.trimIndent()

        val tabs = MusicDlClient.parsePlaylistSourceTabsFromHtml(html)
        assertEquals(4, tabs.size)
        assertEquals(listOf("netease", "qq", "kugou", "kuwo"), tabs.map { it.source })
        assertEquals(2, tabs[0].playlists.size)
        assertEquals(1, tabs[1].playlists.size)
        assertEquals(1, tabs[2].playlists.size)
        assertEquals("暂时无法获取", tabs[3].error)

        val mixed = MusicDlClient.interleavePlaylistTabs(tabs)
        assertEquals(listOf("netease", "qq", "kugou", "netease"), mixed.map { it.source })
    }

    @Test
    fun normalizeRelativeDir_sanitizesCustomPaths() {
        assertEquals("Music/music-dl", MusicDlPrefs.normalizeRelativeDir(""))
        assertEquals("Music/听澜", MusicDlPrefs.normalizeRelativeDir("听澜"))
        assertEquals("Music/Tinglan/Lossless", MusicDlPrefs.normalizeRelativeDir("/sdcard/Music/Tinglan/Lossless/"))
        assertEquals("Download/MyMusic", MusicDlPrefs.normalizeRelativeDir("download\\MyMusic"))
        assertEquals("Music/Safe", MusicDlPrefs.normalizeRelativeDir("../Safe"))
    }

    @Test
    fun musicDlSite_derivesNameAndNormalizesServerUrl() {
        val named = MusicDlSite(
            id = "site_home",
            name = "家里 NAS",
            baseUrl = "https://music.example.com:8443/music",
            username = "admin",
            password = "secret",
            cookiesJson = """{"session":"ok"}""",
            sources = "netease,qq",
        )
        val unnamed = named.copy(name = "", cookiesJson = "")
        assertEquals("家里 NAS", named.displayName)
        assertEquals(true, named.hasCookies)
        assertEquals("music.example.com:8443", unnamed.displayName)
        assertEquals(false, unnamed.hasCookies)
        assertEquals("https://nas.local/music", MusicDlPrefs.normalizeServerUrl("nas.local"))
        assertEquals("http://192.168.1.10:8080/music", MusicDlPrefs.normalizeServerUrl("http://192.168.1.10:8080/"))
        assertEquals("https://example.com/custom", MusicDlPrefs.normalizeServerUrl("https://example.com/custom/"))
    }

    @Test
    fun rankSwitchCandidates_prefersFullLengthOtherPlatformOverTrialClip() {
        val current = MusicDlSong(
            id = "n1",
            source = "netease",
            name = "晴天",
            artist = "周杰伦",
            durationSec = 269,
        )
        val trialQq = MusicDlSong(
            id = "q1",
            source = "qq",
            name = "晴天",
            artist = "周杰伦",
            durationSec = 30,
            bitrate = "128k",
        )
        val fullKuwo = MusicDlSong(
            id = "kw1",
            source = "kuwo",
            name = "晴天",
            artist = "周杰伦",
            durationSec = 269,
            bitrate = "320k",
        )
        val sameNetease = current.copy()

        assertEquals(true, MusicDlPlaybackHelper.isSuspectedTrialClip(30, 269))
        assertEquals(false, MusicDlPlaybackHelper.isSuspectedTrialClip(269, 269))

        val ranked = MusicDlPlaybackHelper.rankSwitchCandidates(
            listOf(trialQq, sameNetease, fullKuwo),
            current,
            actualDurationSec = 30,
        )
        assertEquals("kuwo", ranked[0].song.source)
        assertEquals(false, ranked[0].suspectedTrial)
        assertEquals("qq", ranked.last().song.source)
        assertEquals(true, ranked.last().suspectedTrial)
    }
}
