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
}
