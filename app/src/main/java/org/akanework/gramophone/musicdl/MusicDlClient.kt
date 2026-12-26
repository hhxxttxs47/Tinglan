package org.akanework.gramophone.musicdl

import android.content.Context
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.FormBody
import okhttp3.HttpUrl
import okhttp3.HttpUrl.Companion.toHttpUrlOrNull
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import org.json.JSONArray
import org.json.JSONObject
import org.jsoup.Jsoup
import java.io.IOException
import java.net.URLEncoder
import java.util.concurrent.TimeUnit

object MusicDlClient {
    private val jsonMediaType = "application/json; charset=utf-8".toMediaType()
    private val authLock = Any()
    @Volatile
    private var cachedQualityChoices: Map<String, List<MusicDlQualityOption>>? = null

    fun clearRuntimeCaches() {
        cachedQualityChoices = null
    }

    val httpClient: OkHttpClient by lazy {
        OkHttpClient.Builder()
            .connectTimeout(15, TimeUnit.SECONDS)
            .readTimeout(45, TimeUnit.SECONDS)
            .writeTimeout(30, TimeUnit.SECONDS)
            .followRedirects(false)
            .build()
    }

    val downloadHttpClient: OkHttpClient by lazy {
        OkHttpClient.Builder()
            .connectTimeout(20, TimeUnit.SECONDS)
            .readTimeout(180, TimeUnit.SECONDS)
            .writeTimeout(30, TimeUnit.SECONDS)
            .followRedirects(false)
            .build()
    }

    fun createCoverOkHttpClient(context: Context): OkHttpClient {
        val appCtx = context.applicationContext
        return OkHttpClient.Builder()
            .connectTimeout(15, TimeUnit.SECONDS)
            .readTimeout(30, TimeUnit.SECONDS)
            .addInterceptor { chain ->
                val req = chain.request()
                val urlStr = req.url.toString()
                if (isSameOriginAsServer(appCtx, urlStr)) {
                    val cookieHeader = MusicDlPrefs.getCookieHeader(appCtx)
                    if (cookieHeader.isNotBlank()) {
                        return@addInterceptor chain.proceed(
                            req.newBuilder().header("Cookie", cookieHeader).build()
                        )
                    }
                }
                chain.proceed(req)
            }
            .build()
    }

    fun getAuthHeaders(context: Context): Map<String, String> {
        val cookieHeader = MusicDlPrefs.getCookieHeader(context)
        return if (cookieHeader.isNotBlank()) {
            mapOf("Cookie" to cookieHeader)
        } else {
            emptyMap()
        }
    }

    private fun baseUrl(context: Context): String = MusicDlPrefs.getNormalizedBaseUrl(context)

    fun isSameOriginAsServer(context: Context, url: String): Boolean {
        val server = baseUrl(context).toHttpUrlOrNull() ?: return false
        val target = url.toHttpUrlOrNull() ?: return false
        return server.scheme.equals(target.scheme, ignoreCase = true) &&
            server.host.equals(target.host, ignoreCase = true) &&
            server.port == target.port
    }

    fun resolveCoverUrl(context: Context, cover: String, source: String): String {
        val raw = cover.trim()
        if (raw.isBlank()) return ""
        if (raw.startsWith("data:")) return ""
        if (raw.startsWith("/")) {
            val parsed = baseUrl(context).toHttpUrlOrNull()
            return if (parsed != null) {
                val portPart = if ((parsed.scheme == "http" && parsed.port == 80) ||
                    (parsed.scheme == "https" && parsed.port == 443)
                ) "" else ":${parsed.port}"
                "${parsed.scheme}://${parsed.host}$portPart$raw"
            } else {
                raw
            }
        }
        return raw
    }

    fun buildStreamUrl(context: Context, song: MusicDlSong): String {
        return buildDownloadUrl(context, song, stream = true, embedMeta = false)
    }

    fun buildDownloadUrl(
        context: Context,
        song: MusicDlSong,
        stream: Boolean = false,
        embedMeta: Boolean = MusicDlPrefs.isEmbedMetaEnabled(context),
        quality: String = "",
    ): String {
        val base = baseUrl(context)
        val params = linkedMapOf(
            "id" to song.id,
            "source" to song.source,
            "name" to song.name,
            "artist" to song.artist,
        )
        if (song.album.isNotBlank()) params["album"] = song.album
        if (song.albumId.isNotBlank()) params["album_id"] = song.albumId
        if (song.cover.isNotBlank()) params["cover"] = song.cover
        if (song.durationSec > 0) params["duration"] = song.durationSec.toString()
        if (song.extraJson.isNotBlank()) params["extra"] = song.extraJson
        val normalizedQuality = quality.trim()
        if (!stream && normalizedQuality.isNotBlank() && !normalizedQuality.equals("auto", ignoreCase = true)) {
            params["quality"] = normalizedQuality
        }
        if (stream) {
            params["stream"] = "1"
        } else if (embedMeta) {
            params["embed"] = "1"
        }
        val query = params.entries.joinToString("&") { (k, v) ->
            "${enc(k)}=${enc(v)}"
        }
        return "$base/download?$query"
    }

    fun buildLyricUrl(context: Context, song: MusicDlSong): String {
        val base = baseUrl(context)
        val params = linkedMapOf(
            "id" to song.id,
            "source" to song.source,
            "name" to song.name,
            "artist" to song.artist,
            "format" to "line",
        )
        if (song.album.isNotBlank()) params["album"] = song.album
        if (song.durationSec > 0) params["duration"] = song.durationSec.toString()
        if (song.extraJson.isNotBlank()) params["extra"] = song.extraJson
        val query = params.entries.joinToString("&") { (k, v) ->
            "${enc(k)}=${enc(v)}"
        }
        return "$base/lyric?$query"
    }

    private fun enc(value: String): String = URLEncoder.encode(value, "UTF-8")

    private fun buildRequest(
        context: Context,
        url: String,
        method: String = "GET",
        jsonBody: String? = null,
        isAjax: Boolean = true,
        acceptHeader: String? = null,
    ): Request {
        val builder = Request.Builder().url(url)
        if (isAjax) {
            builder.header("X-Requested-With", "XMLHttpRequest")
        }
        if (!acceptHeader.isNullOrBlank()) {
            builder.header("Accept", acceptHeader)
        }
        val cookieHeader = MusicDlPrefs.getCookieHeader(context)
        if (cookieHeader.isNotBlank()) {
            builder.header("Cookie", cookieHeader)
        }
        when (method.uppercase()) {
            "POST" -> builder.post((jsonBody ?: "{}").toRequestBody(jsonMediaType))
            "PUT" -> builder.put((jsonBody ?: "{}").toRequestBody(jsonMediaType))
            "DELETE" -> {
                if (jsonBody != null) {
                    builder.delete(jsonBody.toRequestBody(jsonMediaType))
                } else {
                    builder.delete()
                }
            }
            else -> builder.get()
        }
        return builder.build()
    }

    internal fun parseSetCookieHeaders(setCookieHeaders: List<String>): Map<String, String> {
        val out = LinkedHashMap<String, String>()
        for (raw in setCookieHeaders) {
            val firstSegment = raw.substringBefore(';').trim()
            val eq = firstSegment.indexOf('=')
            if (eq <= 0) continue
            val name = firstSegment.substring(0, eq).trim()
            val value = firstSegment.substring(eq + 1).trim()
            if (name.isNotBlank()) {
                // Skip expired deletion cookies (Max-Age=0 or empty value)
                val lower = raw.lowercase()
                val isDeletion = value.isBlank() || lower.contains("max-age=0") || lower.contains("max-age=-")
                if (!isDeletion) {
                    out[name] = value
                }
            }
        }
        return out
    }

    private fun captureResponseCookies(context: Context, setCookieHeaders: List<String>): Int {
        val parsed = parseSetCookieHeaders(setCookieHeaders)
        if (parsed.isNotEmpty()) {
            MusicDlPrefs.mergeCookies(context, parsed)
        }
        return parsed.size
    }

    private fun postFormLogin(
        context: Context,
        loginUrl: String,
        fields: Map<String, String>,
    ): Boolean {
        val formBuilder = FormBody.Builder()
        fields.forEach { (k, v) -> formBuilder.add(k, v) }
        val reqBuilder = Request.Builder()
            .url(loginUrl)
            .header("Accept", "text/html,application/xhtml+xml,*/*")
            .post(formBuilder.build())
        val existingCookie = MusicDlPrefs.getCookieHeader(context)
        if (existingCookie.isNotBlank()) {
            reqBuilder.header("Cookie", existingCookie)
        }
        httpClient.newCall(reqBuilder.build()).execute().use { resp ->
            val captured = captureResponseCookies(context, resp.headers("Set-Cookie"))
            return captured > 0
        }
    }

    private fun originOf(url: HttpUrl): String {
        val portPart = if ((url.scheme == "http" && url.port == 80) ||
            (url.scheme == "https" && url.port == 443)
        ) "" else ":${url.port}"
        return "${url.scheme}://${url.host}$portPart"
    }

    /**
     * Supports both:
     * 1. Reverse-proxy password gateway (e.g. 303 -> /__login?next=/music/, POST /__login with password + next)
     * 2. Native go-music-dl auth (POST {base}/login with username + password)
     * Can authenticate through both layers if stacked.
     */
    fun tryLoginSync(context: Context): Boolean = synchronized(authLock) {
        val password = MusicDlPrefs.getPassword(context)
        val username = MusicDlPrefs.getUsername(context)
        if (password.isBlank()) return false

        val base = baseUrl(context)
        val parsedBase = base.toHttpUrlOrNull() ?: return false
        val origin = originOf(parsedBase)
        val basePath = parsedBase.encodedPath.trimEnd('/').ifBlank { "/music" }
        var gotAnyCookie = false

        // Step 1: Probe HTML redirect on {base}/ to discover reverse-proxy login URL (like /__login)
        val probeReq = buildRequest(
            context = context,
            url = "$base/",
            isAjax = false,
            acceptHeader = "text/html,application/xhtml+xml,*/*"
        )
        var discoveredLoginUrl: String? = null
        runCatching {
            httpClient.newCall(probeReq).execute().use { resp ->
                if (captureResponseCookies(context, resp.headers("Set-Cookie")) > 0) {
                    gotAnyCookie = true
                }
                val location = resp.header("Location")?.trim().orEmpty()
                if (resp.code in 300..399 && location.isNotBlank()) {
                    discoveredLoginUrl = parsedBase.resolve(location)?.newBuilder()?.query(null)?.build()?.toString()
                }
            }
        }

        // Step 2: If a gateway login URL (like /__login) was discovered, inspect & post to it
        if (!discoveredLoginUrl.isNullOrBlank()) {
            val target = discoveredLoginUrl!!
            val isGatewayLogin = !target.endsWith("$basePath/login", ignoreCase = true)
            if (isGatewayLogin) {
                val fields = linkedMapOf(
                    "password" to password,
                    "next" to "$basePath/",
                )
                if (username.isNotBlank()) {
                    fields["username"] = username
                }
                if (runCatching { postFormLogin(context, target, fields) }.getOrDefault(false)) {
                    gotAnyCookie = true
                }
            }
        }

        // Step 3: Fallback attempt to {origin}/__login if no cookie obtained yet
        if (!gotAnyCookie) {
            val gatewayUrl = "$origin/__login"
            val fields = linkedMapOf(
                "password" to password,
                "next" to "$basePath/",
            )
            if (username.isNotBlank()) {
                fields["username"] = username
            }
            if (runCatching { postFormLogin(context, gatewayUrl, fields) }.getOrDefault(false)) {
                gotAnyCookie = true
            }
        }

        // Step 4: Native go-music-dl login ({base}/login) if username is set or if backend still redirects to /login
        val needsNativeLogin = username.isNotBlank() ||
            discoveredLoginUrl?.endsWith("$basePath/login", ignoreCase = true) == true
        if (needsNativeLogin) {
            val nativeUser = username.ifBlank { "admin" }
            val fields = linkedMapOf(
                "username" to nativeUser,
                "password" to password,
                "next" to basePath,
            )
            if (runCatching { postFormLogin(context, "$base/login", fields) }.getOrDefault(false)) {
                gotAnyCookie = true
            }
        }

        gotAnyCookie
    }

    suspend fun ensureAuthenticated(context: Context): Boolean = withContext(Dispatchers.IO) {
        if (MusicDlPrefs.getPassword(context).isBlank()) return@withContext true
        if (MusicDlPrefs.getCookies(context).isNotEmpty()) return@withContext true
        tryLoginSync(context)
    }

    private fun isAuthFailure(code: Int, location: String?): Boolean {
        if (code == 401) return true
        if (code in 300..399 && !location.isNullOrBlank()) {
            val lower = location.lowercase()
            if (lower.contains("login") || lower.contains("auth")) return true
        }
        return false
    }

    private fun executeWithAuth(
        context: Context,
        url: String,
        method: String = "GET",
        jsonBody: String? = null,
        isAjax: Boolean = true,
    ): Pair<Int, String> {
        fun callOnce(): Triple<Int, String, String?> {
            val req = buildRequest(context, url, method, jsonBody, isAjax)
            httpClient.newCall(req).execute().use { resp ->
                captureResponseCookies(context, resp.headers("Set-Cookie"))
                val location = resp.header("Location")
                val body = resp.body?.string().orEmpty()
                return Triple(resp.code, body, location)
            }
        }

        var (code, body, location) = callOnce()
        if (isAuthFailure(code, location) && tryLoginSync(context)) {
            val retried = callOnce()
            code = retried.first
            body = retried.second
        }
        return code to body
    }

    suspend fun testConnection(context: Context): Result<String> = withContext(Dispatchers.IO) {
        runCatching {
            val base = baseUrl(context)
            val (healthCode, _) = executeWithAuth(context, "$base/healthz", isAjax = false)
            if (healthCode == 401 || healthCode in 300..399) {
                throw IOException("认证失败 (HTTP $healthCode)，请检查登录密码是否正确")
            }
            if (healthCode !in 200..299) {
                throw IOException("健康检查失败 (HTTP $healthCode)")
            }
            val (colCode, colBody) = executeWithAuth(context, "$base/collections?include_imported=1")
            if (colCode == 401 || colCode in 300..399) {
                throw IOException("服务需要登录鉴权，请检查密码或管理员账号是否正确")
            }
            if (colCode !in 200..299) {
                throw IOException("接口异常 (HTTP $colCode): ${colBody.take(120)}")
            }
            val count = runCatching { JSONArray(colBody).length() }.getOrDefault(0)
            val cookieNames = MusicDlPrefs.getCookies(context).keys.joinToString(",")
            val authNote = if (cookieNames.isNotBlank()) "，已登录" else ""
            "连接成功$authNote（服务端共 $count 个歌单）"
        }
    }

    suspend fun searchSongs(
        context: Context,
        query: String,
        sources: List<String>? = null,
    ): Result<List<MusicDlSong>> = withContext(Dispatchers.IO) {
        runCatching {
            val q = query.trim()
            if (q.isBlank()) return@runCatching emptyList()
            val base = baseUrl(context)
            val useSources = sources ?: MusicDlPrefs.getSources(context)
            val sourceParams = if (q.startsWith("http://") || q.startsWith("https://")) {
                ""
            } else {
                useSources.joinToString("") { "&sources=${enc(it)}" }
            }
            val url = "$base/search?q=${enc(q)}&type=song$sourceParams&page_size=100"
            val (code, html) = executeWithAuth(context, url, isAjax = false)
            if (code == 401 || code in 300..399) {
                throw IOException("未登录或密码错误 (HTTP $code)，请先在 Music-DL 设置中填写密码")
            }
            if (code !in 200..299) {
                throw IOException("搜索失败 (HTTP $code)")
            }
            parseSongsFromHtml(html)
        }
    }

    suspend fun searchPlaylists(
        context: Context,
        query: String,
    ): Result<List<MusicDlPlaylistCard>> = withContext(Dispatchers.IO) {
        runCatching {
            val q = query.trim()
            if (q.isBlank()) return@runCatching emptyList()
            val base = baseUrl(context)
            val url = "$base/search?q=${enc(q)}&type=playlist&page_size=50"
            val (code, html) = executeWithAuth(context, url, isAjax = false)
            if (code == 401 || code in 300..399) {
                throw IOException("未登录或密码错误 (HTTP $code)")
            }
            if (code !in 200..299) {
                throw IOException("搜索歌单失败 (HTTP $code)")
            }
            parsePlaylistsFromHtml(html)
        }
    }

    suspend fun getCollections(
        context: Context,
        includeImported: Boolean = true,
    ): Result<List<MusicDlCollection>> = withContext(Dispatchers.IO) {
        runCatching {
            val base = baseUrl(context)
            val flag = if (includeImported) "1" else "0"
            val (code, body) = executeWithAuth(context, "$base/collections?include_imported=$flag")
            if (code == 401 || code in 300..399) {
                throw IOException("未登录或密码错误 (HTTP $code)，请前往 Music-DL 设置检查密码")
            }
            if (code !in 200..299) {
                throw IOException("获取服务端歌单失败 (HTTP $code)")
            }
            val arr = JSONArray(body)
            val list = ArrayList<MusicDlCollection>(arr.length())
            for (i in 0 until arr.length()) {
                val obj = arr.getJSONObject(i)
                list.add(
                    MusicDlCollection(
                        id = obj.optLong("id"),
                        name = obj.optString("name"),
                        description = obj.optString("description"),
                        cover = obj.optString("cover"),
                        kind = obj.optString("kind", "manual"),
                        contentType = obj.optString("content_type", "playlist"),
                        source = obj.optString("source", "local"),
                        externalId = obj.optString("external_id"),
                        link = obj.optString("link"),
                        creator = obj.optString("creator"),
                        trackCount = obj.optInt("track_count", 0),
                    )
                )
            }
            list
        }
    }

    suspend fun getCollectionSongs(
        context: Context,
        collectionId: Long,
    ): Result<List<MusicDlSong>> = withContext(Dispatchers.IO) {
        runCatching {
            val base = baseUrl(context)
            val (code, body) = executeWithAuth(context, "$base/collections/$collectionId/songs")
            if (code !in 200..299) {
                throw IOException("获取歌单曲目失败 (HTTP $code)")
            }
            val arr = JSONArray(body)
            val list = ArrayList<MusicDlSong>(arr.length())
            for (i in 0 until arr.length()) {
                list.add(MusicDlSong.fromJson(arr.getJSONObject(i)))
            }
            list
        }
    }

    suspend fun createCollection(
        context: Context,
        name: String,
        description: String = "",
    ): Result<Long> = withContext(Dispatchers.IO) {
        runCatching {
            val base = baseUrl(context)
            val payload = JSONObject().apply {
                put("name", name.trim())
                put("description", description.trim())
            }.toString()
            val (code, body) = executeWithAuth(context, "$base/collections", "POST", payload)
            if (code !in 200..299) {
                throw IOException("创建歌单失败 (HTTP $code): $body")
            }
            JSONObject(body).optLong("id")
        }
    }

    suspend fun addSongToCollection(
        context: Context,
        collectionId: Long,
        song: MusicDlSong,
    ): Result<Unit> = withContext(Dispatchers.IO) {
        runCatching {
            val base = baseUrl(context)
            val payload = JSONObject().apply {
                put("id", song.id)
                put("source", song.source)
                put("name", song.name)
                put("artist", song.artist)
                put("cover", song.cover)
                put("duration", song.durationSec)
                if (song.extraJson.isNotBlank()) {
                    val parsedExtra = runCatching { JSONObject(song.extraJson) }.getOrNull()
                    put("extra", parsedExtra ?: song.extraJson)
                }
            }.toString()
            val (code, body) = executeWithAuth(
                context,
                "$base/collections/$collectionId/songs",
                "POST",
                payload
            )
            if (code !in 200..299) {
                throw IOException("添加到歌单失败 (HTTP $code): $body")
            }
        }
    }

    suspend fun removeSongFromCollection(
        context: Context,
        collectionId: Long,
        song: MusicDlSong,
    ): Result<Unit> = withContext(Dispatchers.IO) {
        runCatching {
            val base = baseUrl(context)
            val url = "$base/collections/$collectionId/songs?id=${enc(song.id)}&source=${enc(song.source)}"
            val (code, body) = executeWithAuth(context, url, "DELETE")
            if (code !in 200..299) {
                throw IOException("移出歌单失败 (HTTP $code): $body")
            }
        }
    }

    suspend fun importCollection(
        context: Context,
        card: MusicDlPlaylistCard,
    ): Result<Long> = withContext(Dispatchers.IO) {
        runCatching {
            val base = baseUrl(context)
            val payload = JSONObject().apply {
                put("name", card.name)
                put("description", card.description)
                put("cover", card.cover)
                put("creator", card.creator)
                put("track_count", card.trackCount)
                put("source", card.source)
                put("external_id", card.id)
                put("link", card.link)
                put("content_type", if (card.kind == "album") "album" else "playlist")
            }.toString()
            val (code, body) = executeWithAuth(context, "$base/collections/import", "POST", payload)
            if (code !in 200..299) {
                throw IOException("导入歌单失败 (HTTP $code): $body")
            }
            JSONObject(body).optLong("id")
        }
    }

    suspend fun getRecommendPlaylistTabs(context: Context): Result<List<MusicDlPlaylistSourceTab>> =
        withContext(Dispatchers.IO) {
            runCatching {
                val base = baseUrl(context)
                val (code, html) = executeWithAuth(context, "$base/recommend", isAjax = false)
                if (code == 401 || code in 300..399) {
                    throw IOException("未登录或密码错误 (HTTP $code)")
                }
                if (code !in 200..299) {
                    throw IOException("获取推荐歌单失败 (HTTP $code)")
                }
                parsePlaylistSourceTabsFromHtml(html)
            }
        }

    suspend fun getRecommendPlaylists(context: Context): Result<List<MusicDlPlaylistCard>> =
        getRecommendPlaylistTabs(context).map { tabs -> interleavePlaylistTabs(tabs) }

    suspend fun getUserPlaylistTabs(context: Context): Result<List<MusicDlPlaylistSourceTab>> =
        withContext(Dispatchers.IO) {
            runCatching {
                val base = baseUrl(context)
                val (code, html) = executeWithAuth(context, "$base/user_playlists", isAjax = false)
                if (code == 401 || code in 300..399) {
                    throw IOException("未登录或密码错误 (HTTP $code)")
                }
                if (code !in 200..299) {
                    throw IOException("获取平台个人歌单失败 (HTTP $code)")
                }
                parsePlaylistSourceTabsFromHtml(html)
            }
        }

    suspend fun getUserPlaylists(context: Context): Result<List<MusicDlPlaylistCard>> =
        getUserPlaylistTabs(context).map { tabs -> interleavePlaylistTabs(tabs) }

    suspend fun getPlaylistSongs(
        context: Context,
        card: MusicDlPlaylistCard,
    ): Result<List<MusicDlSong>> = withContext(Dispatchers.IO) {
        runCatching {
            val base = baseUrl(context)
            val route = if (card.kind == "album") "album" else "playlist"
            val params = buildString {
                append("id=").append(enc(card.id))
                append("&source=").append(enc(card.source))
                if (card.link.isNotBlank()) append("&link=").append(enc(card.link))
                append("&page_size=200")
            }
            val (code, html) = executeWithAuth(context, "$base/$route?$params", isAjax = false)
            if (code !in 200..299) {
                throw IOException("获取歌单详情失败 (HTTP $code)")
            }
            parseSongsFromHtml(html)
        }
    }

    suspend fun fetchLyric(context: Context, song: MusicDlSong): String? =
        withContext(Dispatchers.IO) {
            runCatching {
                val url = buildLyricUrl(context, song)
                val (code, body) = executeWithAuth(context, url, isAjax = false)
                if (code in 200..299 && body.isNotBlank() && !body.contains("纯音乐 / 无歌词")) {
                    body
                } else {
                    null
                }
            }.getOrNull()
        }

    suspend fun switchSource(
        context: Context,
        song: MusicDlSong,
        target: String = "",
    ): MusicDlSong? = withContext(Dispatchers.IO) {
        fun tryMode(autoFlag: Int): MusicDlSong? {
            val base = baseUrl(context)
            val params = buildString {
                append("auto=").append(autoFlag)
                append("&name=").append(enc(song.name))
                append("&artist=").append(enc(song.artist))
                append("&source=").append(enc(song.source))
                if (song.durationSec > 0) append("&duration=").append(song.durationSec)
                if (target.isNotBlank()) append("&target=").append(enc(target))
            }
            val (code, body) = executeWithAuth(context, "$base/switch_source?$params")
            if (code !in 200..299 || body.isBlank()) return null
            val obj = runCatching { JSONObject(body) }.getOrNull() ?: return null
            val switched = MusicDlSong.fromJson(obj)
            return if (switched.id.isNotBlank() && switched.source.isNotBlank()) switched else null
        }

        runCatching { tryMode(1) ?: tryMode(0) }.getOrNull()
    }

    suspend fun getQualityOptionsForSource(
        context: Context,
        source: String,
    ): List<MusicDlQualityOption> = withContext(Dispatchers.IO) {
        val srcKey = source.trim().lowercase()
        val map = cachedQualityChoices ?: runCatching {
            val base = baseUrl(context)
            val (code, body) = executeWithAuth(context, "$base/settings")
            if (code !in 200..299 || body.isBlank()) return@runCatching null
            val root = JSONObject(body)
            val choicesObj = root.optJSONObject("audioQualityChoices")
                ?: root.optJSONObject("audioQualityOptions")
                ?: return@runCatching null
            val parsed = LinkedHashMap<String, List<MusicDlQualityOption>>()
            val keys = choicesObj.keys()
            while (keys.hasNext()) {
                val k = keys.next().lowercase()
                val arr = choicesObj.optJSONArray(k) ?: continue
                val opts = ArrayList<MusicDlQualityOption>(arr.length())
                for (i in 0 until arr.length()) {
                    val o = arr.optJSONObject(i) ?: continue
                    val value = o.optString("value").trim()
                    val label = o.optString("label").trim().ifBlank {
                        MusicDlQualityOption.displayLabel(value)
                    }
                    if (value.isNotBlank()) {
                        opts.add(MusicDlQualityOption(value, label))
                    }
                }
                if (opts.isNotEmpty()) parsed[k] = opts
            }
            if (parsed.isNotEmpty()) {
                cachedQualityChoices = parsed
                parsed
            } else {
                null
            }
        }.getOrNull()

        val sourceOpts = map?.get(srcKey).orEmpty()
        if (sourceOpts.isEmpty()) {
            MusicDlQualityOption.DEFAULT_OPTIONS
        } else {
            val result = ArrayList<MusicDlQualityOption>(sourceOpts.size + 1)
            if (sourceOpts.none { it.value.equals("auto", ignoreCase = true) }) {
                result.add(MusicDlQualityOption("auto", "自动最高品质（推荐）"))
            }
            result.addAll(sourceOpts)
            result
        }
    }

    fun parseSongsFromHtml(html: String): List<MusicDlSong> {
        val doc = Jsoup.parse(html)
        val cards = doc.select("li.song-card")
        val result = ArrayList<MusicDlSong>(cards.size)
        for (el in cards) {
            val id = el.attr("data-id").trim()
            val source = el.attr("data-source").trim()
            if (id.isEmpty() || source.isEmpty()) continue
            result.add(
                MusicDlSong(
                    id = id,
                    source = source,
                    name = el.attr("data-name").trim(),
                    artist = el.attr("data-artist").trim(),
                    album = el.attr("data-album").trim(),
                    albumId = el.attr("data-album-id").trim(),
                    durationSec = el.attr("data-duration").trim().toIntOrNull() ?: 0,
                    cover = el.attr("data-cover").trim(),
                    extraJson = el.attr("data-extra").trim(),
                    size = el.attr("data-sort-size").trim(),
                    bitrate = el.attr("data-sort-bitrate").trim(),
                )
            )
        }
        return result
    }

    fun sourceDisplayName(source: String): String = when (source.trim().lowercase()) {
        "netease" -> "网易云"
        "qq" -> "QQ音乐"
        "kugou" -> "酷狗"
        "kuwo" -> "酷我"
        "spotify" -> "Spotify"
        "soda" -> "汽水"
        "bilibili" -> "B站"
        "joox" -> "JOOX"
        "migu" -> "咪咕"
        else -> source.trim().ifBlank { "未知" }
    }

    fun interleavePlaylistTabs(tabs: List<MusicDlPlaylistSourceTab>): List<MusicDlPlaylistCard> {
        if (tabs.isEmpty()) return emptyList()
        if (tabs.size == 1) return tabs[0].playlists
        val out = ArrayList<MusicDlPlaylistCard>()
        val seen = HashSet<String>()
        val maxLen = tabs.maxOfOrNull { it.playlists.size } ?: 0
        for (i in 0 until maxLen) {
            for (tab in tabs) {
                val card = tab.playlists.getOrNull(i) ?: continue
                if (seen.add("${card.source}:${card.id}")) {
                    out.add(card)
                }
            }
        }
        return out
    }

    fun parsePlaylistSourceTabsFromHtml(html: String): List<MusicDlPlaylistSourceTab> {
        val doc = Jsoup.parse(html)
        val tabButtons = doc.select(".category-source-tab")
        val tabs = ArrayList<MusicDlPlaylistSourceTab>()
        val seenSources = HashSet<String>()

        if (tabButtons.isNotEmpty()) {
            for (btn in tabButtons) {
                val targetId = btn.attr("data-target").trim()
                val panel = if (targetId.isNotBlank()) doc.getElementById(targetId) else null
                val cards = if (panel != null) parsePlaylistCardsFromElements(panel.select("div.playlist-card")) else emptyList()
                val inferredSource = targetId.substringAfterLast('-', "").trim()
                    .ifBlank { cards.firstOrNull()?.source.orEmpty() }
                    .lowercase()
                if (inferredSource.isBlank() || !seenSources.add(inferredSource)) continue
                val rawLabel = btn.selectFirst(".category-source-tab-name")?.text()?.trim().orEmpty()
                val label = rawLabel.ifBlank { sourceDisplayName(inferredSource) }
                val count = btn.selectFirst(".category-source-tab-count")?.text()?.trim()?.toIntOrNull()
                    ?: cards.size
                val errText = panel?.selectFirst(".category-source-empty.error")?.text()?.trim().orEmpty()
                tabs.add(
                    MusicDlPlaylistSourceTab(
                        source = inferredSource,
                        label = label,
                        count = count,
                        playlists = cards,
                        error = errText,
                    )
                )
            }
        }

        if (tabs.isNotEmpty()) return tabs

        // Fallback: group flat playlist cards by source
        val flat = parsePlaylistsFromHtml(html)
        if (flat.isEmpty()) return emptyList()
        val grouped = LinkedHashMap<String, MutableList<MusicDlPlaylistCard>>()
        for (card in flat) {
            val key = card.source.trim().lowercase().ifBlank { "other" }
            grouped.getOrPut(key) { ArrayList() }.add(card)
        }
        return grouped.map { (src, list) ->
            MusicDlPlaylistSourceTab(
                source = src,
                label = sourceDisplayName(src),
                count = list.size,
                playlists = list,
            )
        }
    }

    fun parsePlaylistsFromHtml(html: String): List<MusicDlPlaylistCard> {
        val doc = Jsoup.parse(html)
        return parsePlaylistCardsFromElements(doc.select("div.playlist-card"))
    }

    private fun parsePlaylistCardsFromElements(cards: org.jsoup.select.Elements): List<MusicDlPlaylistCard> {
        val result = ArrayList<MusicDlPlaylistCard>(cards.size)
        val seen = HashSet<String>()
        for (el in cards) {
            val dlBtn = el.selectFirst("button.container-download-button")
            val importBtn = el.selectFirst("button[data-external-id]")
            val id = dlBtn?.attr("data-container-id")?.trim().orEmpty()
                .ifBlank { importBtn?.attr("data-external-id")?.trim().orEmpty() }
            val source = dlBtn?.attr("data-container-source")?.trim().orEmpty()
                .ifBlank { importBtn?.attr("data-source")?.trim().orEmpty() }
            val name = dlBtn?.attr("data-playlist-name")?.trim().orEmpty()
                .ifBlank { importBtn?.attr("data-name")?.trim().orEmpty() }
                .ifBlank { el.selectFirst(".playlist-title")?.text()?.trim().orEmpty() }
            if (id.isEmpty() || source.isEmpty() || name.isEmpty()) continue
            val dedupKey = "$source:$id"
            if (!seen.add(dedupKey)) continue

            val cover = importBtn?.attr("data-cover")?.trim().orEmpty()
                .ifBlank { el.selectFirst(".playlist-cover img")?.attr("src")?.trim().orEmpty() }
            val creator = dlBtn?.attr("data-creator")?.trim().orEmpty()
                .ifBlank { importBtn?.attr("data-creator")?.trim().orEmpty() }
                .ifBlank { el.selectFirst(".playlist-author")?.text()?.trim().orEmpty() }
            val link = dlBtn?.attr("data-container-link")?.trim().orEmpty()
                .ifBlank { importBtn?.attr("data-link")?.trim().orEmpty() }
            val kind = dlBtn?.attr("data-container-kind")?.trim().orEmpty()
                .ifBlank { importBtn?.attr("data-content-type")?.trim().orEmpty() }
                .ifBlank { "playlist" }
            val countText = el.selectFirst(".playlist-count")?.text().orEmpty()
            val trackCount = importBtn?.attr("data-track-count")?.toIntOrNull()
                ?: Regex("(\\d+)").find(countText)?.groupValues?.getOrNull(1)?.toIntOrNull()
                ?: 0

            result.add(
                MusicDlPlaylistCard(
                    id = id,
                    source = source,
                    name = name,
                    creator = creator,
                    cover = cover,
                    trackCount = trackCount,
                    link = link,
                    kind = kind,
                    description = importBtn?.attr("data-description")?.trim().orEmpty(),
                )
            )
        }
        return result
    }
}
