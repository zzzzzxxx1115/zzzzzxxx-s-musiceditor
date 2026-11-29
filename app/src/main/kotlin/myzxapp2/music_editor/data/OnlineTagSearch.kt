package myzxapp2.music_editor.data

import android.graphics.Bitmap
import android.graphics.BitmapFactory
import androidx.annotation.StringRes
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withContext
import okhttp3.Call
import okhttp3.Callback
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.Response
import org.json.JSONObject
import myzxapp2.music_editor.R
import myzxapp2.music_editor.util.Strs
import java.io.IOException
import java.net.URLEncoder
import java.time.Instant
import java.time.ZoneId
import java.util.concurrent.TimeUnit
import kotlin.coroutines.resume
import kotlin.coroutines.resumeWithException

/**
 * ============================================================================
 * 在线标签搜索 —— 多数据源实现（对齐参考应用「音乐标签」的 Web/ 包）
 * ============================================================================
 *
 * 参考应用（反编译 Web/SearchSongInfo.java 的 source 枚举 + 各 Searcher 类）
 * 声明了 6 个源。逐个核对后，本应用接入 4 个「公开接口、无需签名」的源：
 *
 *   ┌────────────┬───────────────────────────────────────────────────────┐
 *   │ 源         │ 接口                                                  │
 *   ├────────────┼───────────────────────────────────────────────────────┤
 *   │ 网易云     │ music.163.com/api/search/get + /api/song/detail       │
 *   │ QQ音乐     │ c.y.qq.com/soso/fcgi-bin/client_search_cp             │
 *   │ iTunes     │ itunes.apple.com/search（必须换 country，cn 区无曲库） │
 *   │ MusicBrainz│ musicbrainz.org/ws/2/recording（需 UA 带应用标识）    │
 *   └────────────┴───────────────────────────────────────────────────────┘
 *
 * 未接入的源及原因：
 *   - KUWO  ：search.kuwo.cn 返回单引号伪 JSON，且缺专辑名/封面字段，
 *             参考应用 KuwoSearcher 用的是带 token 的私有接口，不可复用；
 *   - VGMDB ：仅覆盖日系游戏音乐，站点常年 502；
 *   - weapi/eapi：网易/QQ 的加密接口需要 AES+RSA 签名（参考应用也只是用
 *     未加密的旧 API，本项目同样走旧 API，实测 2026 年仍可用）。
 *
 * 【网络层】全部 OkHttp：
 *   - 单例 client（连接池/线程池复用）；
 *   - enqueue 回调经 suspendCancellableCoroutine 桥接为挂起函数，
 *     协程取消时 cancel() 请求；
 *   - Coil 3 复用同一 client（见 MusicApplication）。
 */
object OnlineTagSearch {

    /**
     * 可选数据源（UI 上用 FilterChip 一排切换）。
     * 显示名一律放 strings.xml，这里只持资源 ID；
     * [label] 供数据层（结果徽标）取当前文本，Compose 侧用 labelRes()。
     */
    enum class TagSource(@StringRes val resId: Int) {
        ALL(R.string.src_all),
        NETEASE(R.string.src_netease),
        QQ(R.string.src_qq),
        ITUNES(R.string.src_itunes),
        MUSICBRAINZ(R.string.src_musicbrainz),
        ;

        /** 当前语言的源名（数据层用，非 Composable）。 */
        val label: String get() = Strs.get(resId)
    }

    /** 一条在线搜索结果（对应参考应用结果列表里的一行）。 */
    data class OnlineResult(
        val title: String,       // 歌曲标题
        val artist: String,      // 艺术家（多歌手用 " / " 连接）
        val album: String,       // 专辑名
        val year: String,        // 发行年份
        val genre: String,       // 流派
        val track: String,       // 专辑内音轨号
        val disc: String,        // 碟号
        val trackCount: Int,     // 专辑总曲目数（写 "3/12" 用）
        val discCount: Int,      // 总碟数
        val artworkUrl: String,  // 高清封面 URL（写回文件用）
        val thumbnailUrl: String = "", // 列表小图 URL
        val source: String = TagSource.ITUNES.label, // 数据源徽标（文案见 strings.xml）
        /** 歌词平台原生 ID（网易歌曲 id / QQ songmid），点选后据此拉 LRC。 */
        val lyricId: String = "",
        /** 歌词来源平台：netease / qq（iTunes/MB 无歌词接口，留空）。 */
        val lyricSource: String = "",
    ) {
        /**
         * 把搜索结果转换成编辑页的标签草稿。
         * 只覆盖【有值】的字段：搜索源没有的信息保留文件原有值，
         * 避免把已有标签清空（与参考应用"填入"行为一致）。
         */
        fun toEditableTag(base: EditableTag): EditableTag = base.copy(
            title = title.ifBlank { base.title },
            artist = artist.ifBlank { base.artist },
            album = album.ifBlank { base.album },
            albumArtist = artist.ifBlank { base.albumArtist },
            year = year.ifBlank { base.year },
            genre = genre.ifBlank { base.genre },
            track = if (track.isBlank()) base.track
            else if (trackCount > 0) "$track/$trackCount" else track,
            disc = if (disc.isBlank()) base.disc
            else if (discCount > 0) "$disc/$discCount" else disc,
        )
    }

    // ------------------------------------------------------------------
    // 网络基础
    // ------------------------------------------------------------------

    private const val TIMEOUT_SECONDS = 12L

    /** iPhone UA：QQ/网易云接口对无 UA 或无移动端 UA 的请求会返回空/403。 */
    private const val UA_IPHONE =
        "Mozilla/5.0 (iPhone; CPU iPhone OS 13_2_3 like Mac OS X) " +
            "AppleWebKit/605.1.15 (KHTML, like Gecko) Version/13.0.3 " +
            "Mobile/15E148 Safari/604.1"

    /** MusicBrainz 要求 UA 带应用标识（否则被限流返回 503）。 */
    private const val UA_MB = "MusicTagEditor/1.0 ( Android )"

    /** 全局唯一 OkHttpClient（线程安全，Coil 共用同一份）。 */
    val client: OkHttpClient by lazy {
        OkHttpClient.Builder()
            .connectTimeout(TIMEOUT_SECONDS, TimeUnit.SECONDS)
            .readTimeout(TIMEOUT_SECONDS, TimeUnit.SECONDS)
            .writeTimeout(TIMEOUT_SECONDS, TimeUnit.SECONDS)
            .retryOnConnectionFailure(true)
            .build()
    }

    // ------------------------------------------------------------------
    // 对外入口
    // ------------------------------------------------------------------

    /**
     * 按指定数据源搜索。
     * @param source ALL 时依次调用全部源并去重合并
     */
    suspend fun searchSongs(keyword: String, source: TagSource = TagSource.ALL): List<OnlineResult> {
        if (keyword.isBlank()) return emptyList()
        return when (source) {
            TagSource.ALL -> searchAllSources(keyword)
            TagSource.NETEASE -> searchNetease(keyword)
            TagSource.QQ -> searchQq(keyword)
            TagSource.ITUNES -> searchITunes(keyword)
            TagSource.MUSICBRAINZ -> searchMusicBrainz(keyword)
        }
    }

    /**
     * 多组关键词依次搜索（对齐参考应用 SearchWebTagActivity 的回退逻辑）：
     *   标题+艺术家 → 专辑+艺术家 → 专辑名 → 文件名猜测
     * 第一组命中即返回，避免"标签写错就永远搜不到"。
     */
    suspend fun searchSongsSmart(
        keywords: List<String>,
        source: TagSource = TagSource.ALL,
    ): List<OnlineResult> {
        for (kw in keywords.map { it.trim() }.filter { it.isNotBlank() }.distinct()) {
            val r = searchSongs(kw, source)
            if (r.isNotEmpty()) return r
        }
        return emptyList()
    }

    /** 全部源依次查询并去重（保留各自 source 徽标）。 */
    private suspend fun searchAllSources(keyword: String): List<OnlineResult> {
        val all = ArrayList<OnlineResult>()
        // 依次调用而非并发：避免同时打四个域名触发风控，单源失败不影响其他
        listOf(
            TagSource.NETEASE, TagSource.QQ, TagSource.ITUNES, TagSource.MUSICBRAINZ,
        ).forEach { s ->
            all += searchSongs(keyword, s)
        }
        // 去重：标题+艺术家+专辑 归一化后相同的只留第一条（顺序即源优先级）
        val seen = HashSet<String>()
        return all.filter { r ->
            val key = buildString {
                append(r.title.trim())
                append('|').append(r.artist.trim())
                append('|').append(r.album.trim())
            }.lowercase()
            seen.add(key)
        }
    }

    // ------------------------------------------------------------------
    // 网易云音乐（music.163.com 旧版公开 API，参考应用 Music163Searcher 同款）
    // ------------------------------------------------------------------

    /**
     * 两步走：
     *   1. /api/search/get 拿歌名/歌手/专辑/发行时间；
     *   2. /api/song/detail?ids=[...] 批量补封面
     *      （搜索接口只给 picId，不给 URL）。
     */
    private suspend fun searchNetease(keyword: String): List<OnlineResult> =
        withContext(Dispatchers.IO) {
            runCatching {
                val s = URLEncoder.encode(keyword.trim(), "UTF-8")
                val listUrl =
                    "https://music.163.com/api/search/get?s=$s&type=1&limit=30&offset=0"
                val body = neteaseGet(listUrl)
                val songs = JSONObject(body)
                    .optJSONObject("result")
                    ?.optJSONArray("songs") ?: return@runCatching emptyList()

                val ids = ArrayList<String>(songs.length())
                val drafts = ArrayList<OnlineResult>(songs.length())
                for (i in 0 until songs.length()) {
                    val o = songs.optJSONObject(i) ?: continue
                    ids += o.optLong("id").toString()
                    val artists = o.optJSONArray("artists")
                    val artistNames = buildString {
                        if (artists != null) {
                            for (j in 0 until artists.length()) {
                                if (isNotEmpty()) append(" / ")
                                append(artists.optJSONObject(j)?.optString("name").orEmpty())
                            }
                        }
                    }
                    val albumObj = o.optJSONObject("album")
                    drafts += OnlineResult(
                        title = o.optString("name"),
                        artist = artistNames,
                        album = albumObj?.optString("name").orEmpty(),
                        year = yearFromMillis(albumObj?.optLong("publishTime") ?: 0L),
                        genre = "",
                        track = "",
                        disc = "",
                        trackCount = 0,
                        discCount = 0,
                        artworkUrl = "",
                        thumbnailUrl = "",
                        source = TagSource.NETEASE.label,
                        lyricId = o.optLong("id").toString(),
                        lyricSource = "netease",
                    )
                }
                // 批量补封面 URL（顺序与 drafts 一致）
                val covers = fetchNeteaseCovers(ids)
                drafts.mapIndexed { i, r ->
                    val pic = covers.getOrNull(i)
                    if (pic.isNullOrBlank()) r
                    else r.copy(
                        // param 参数让网易 CDN 直接返回指定尺寸
                        artworkUrl = "$pic?param=600y600",
                        thumbnailUrl = "$pic?param=130y130",
                    )
                }
            }.getOrDefault(emptyList())
        }

    /** 批量查询歌曲详情，按顺序返回封面 picUrl（查询失败的为 null）。 */
    private suspend fun fetchNeteaseCovers(ids: List<String>): List<String?> {
        if (ids.isEmpty()) return emptyList()
        return runCatching {
            // ids 参数形如 [1,2,3]，方括号必须百分号转义
            val joined = ids.joinToString(",")
            val url = "https://music.163.com/api/song/detail?ids=%5B$joined%5D"
            val body = neteaseGet(url)
            val songs = JSONObject(body).optJSONArray("songs") ?: return@runCatching emptyList()
            val map = HashMap<String, String>()
            for (i in 0 until songs.length()) {
                val o = songs.optJSONObject(i) ?: continue
                val pic = o.optJSONObject("album")?.optString("picUrl").orEmpty()
                if (pic.isNotBlank()) map[o.optString("id")] = pic
            }
            ids.map { map[it] }
        }.getOrDefault(emptyList())
    }

    /** 网易云请求统一走这里（Host/Referer/UA 缺一不可，否则偶发 403）。 */
    private suspend fun neteaseGet(url: String): String {
        val req = Request.Builder()
            .url(url)
            .header("Host", "music.163.com")
            .header("Referer", "http://music.163.com")
            .header("User-Agent", UA_IPHONE)
            .get()
            .build()
        return client.newCall(req).awaitBodyString()
    }

    // ------------------------------------------------------------------
    // QQ 音乐（c.y.qq.com 旧版搜索 CGI，参考应用 QQSearcher 同款）
    // ------------------------------------------------------------------

    private suspend fun searchQq(keyword: String): List<OnlineResult> =
        withContext(Dispatchers.IO) {
            runCatching {
                val w = URLEncoder.encode(keyword.trim(), "UTF-8")
                val url = "https://c.y.qq.com/soso/fcgi-bin/client_search_cp" +
                    "?w=$w&format=json&n=30&p=1&new_json=1&t=0"
                val req = Request.Builder()
                    .url(url)
                    // QQ 接口校验 Referer，缺失时直接返回空歌曲列表
                    .header("Referer", "https://y.qq.com/")
                    .header("User-Agent", UA_IPHONE)
                    .get()
                    .build()
                val body = client.newCall(req).awaitBodyString()
                val list = JSONObject(body)
                    .optJSONObject("data")
                    ?.optJSONObject("song")
                    ?.optJSONArray("list") ?: return@runCatching emptyList()

                val out = ArrayList<OnlineResult>(list.length())
                for (i in 0 until list.length()) {
                    val o = list.optJSONObject(i) ?: continue
                    val singers = o.optJSONArray("singer")
                    val artistNames = buildString {
                        if (singers != null) {
                            for (j in 0 until singers.length()) {
                                if (isNotEmpty()) append(" / ")
                                append(singers.optJSONObject(j)?.optString("name").orEmpty())
                            }
                        }
                    }
                    val albumObj = o.optJSONObject("album")
                    val albumMid = albumObj?.optString("mid").orEmpty()
                    // 封面 URL 规则：T002 为专辑封面，R600x600 / R150x150 尺寸段
                    val cover = if (albumMid.isBlank()) "" else
                        "https://y.gtimg.cn/music/photo_new/T002R600x600M000$albumMid.jpg"
                    val thumb = if (albumMid.isBlank()) "" else
                        "https://y.gtimg.cn/music/photo_new/T002R150x150M000$albumMid.jpg"
                    val trackNo = o.optInt("index_album", 0)
                    val discNo = o.optInt("index_cd", 0)
                    out += OnlineResult(
                        title = o.optString("name").ifBlank { o.optString("title") },
                        artist = artistNames,
                        album = albumObj?.optString("name").orEmpty(),
                        // time_public 形如 "2003-07-31"
                        year = o.optString("time_public").take(4),
                        genre = "",
                        track = if (trackNo > 0) trackNo.toString() else "",
                        // index_cd 从 0 开始，展示时 +1
                        disc = if (o.has("index_cd")) (discNo + 1).toString() else "",
                        trackCount = 0,
                        discCount = 0,
                        artworkUrl = cover,
                        thumbnailUrl = thumb,
                        source = TagSource.QQ.label,
                        lyricId = o.optString("mid"),
                        lyricSource = "qq",
                    )
                }
                out
            }.getOrDefault(emptyList())
        }

    // ------------------------------------------------------------------
    // iTunes（公开免签名，参考应用 b/x/z.java 同款 URL 模板）
    // ------------------------------------------------------------------

    /**
     * 【重要坑位】country 决定查询哪个商店的曲库：
     *   - "cn" 中国区【没有音乐商店】，任何词都返回 resultCount=0；
     *   - 华语歌 tw/hk 命中率最高，欧美歌 us 兜底。
     * 因此按 tw → hk → us 逐区尝试，先命中先用。
     */
    private suspend fun searchITunes(keyword: String): List<OnlineResult> {
        // 设置里可以固定某个地区；"auto" 走 tw → hk → us 逐区尝试
        val fixed = AppSettingsStore.itunesCountry
        val countries = if (fixed.isNotBlank() && fixed != "auto") listOf(fixed)
        else listOf("tw", "hk", "us")
        for (country in countries) {
            val r = searchITunesInCountry(keyword, country)
            if (r.isNotEmpty()) return r
        }
        return emptyList()
    }

    private suspend fun searchITunesInCountry(
        keyword: String,
        country: String,
    ): List<OnlineResult> = withContext(Dispatchers.IO) {
        runCatching {
            val term = URLEncoder.encode(keyword.trim(), "UTF-8")
            val req = Request.Builder()
                .url(
                    "https://itunes.apple.com/search" +
                        "?term=$term&media=music&entity=song&limit=25&country=$country"
                )
                .header("User-Agent", UA_IPHONE)
                .header("Accept", "application/json")
                .get()
                .build()
            val body = client.newCall(req).awaitBodyString()
            val arr = JSONObject(body).optJSONArray("results") ?: return@runCatching emptyList()
            val out = ArrayList<OnlineResult>(arr.length())
            for (i in 0 until arr.length()) {
                val o = arr.optJSONObject(i) ?: continue
                val thumb = o.optString("artworkUrl100")
                out += OnlineResult(
                    title = o.optString("trackName"),
                    artist = o.optString("artistName"),
                    album = o.optString("collectionName"),
                    year = o.optString("releaseDate").take(4),
                    genre = o.optString("primaryGenreName"),
                    track = o.optInt("trackNumber", 0).takeIf { it > 0 }?.toString() ?: "",
                    disc = o.optInt("discNumber", 0).takeIf { it > 0 }?.toString() ?: "",
                    trackCount = o.optInt("trackCount", 0),
                    discCount = o.optInt("discCount", 0),
                    // 接口给 100x100，替换尺寸段拿 600x600 做内嵌封面
                    artworkUrl = thumb.replace("100x100bb", "600x600bb"),
                    thumbnailUrl = thumb,
                    source = TagSource.ITUNES.label,
                )
            }
            out
        }.getOrDefault(emptyList())
    }

    // ------------------------------------------------------------------
    // MusicBrainz（开放数据库，需 UA 标识，参考应用 MUSIC_BRAINZ 源）
    // ------------------------------------------------------------------

    private suspend fun searchMusicBrainz(keyword: String): List<OnlineResult> =
        withContext(Dispatchers.IO) {
            runCatching {
                val q = URLEncoder.encode(keyword.trim(), "UTF-8")
                val url = "https://musicbrainz.org/ws/2/recording" +
                    "?query=$q&fmt=json&limit=25"
                val req = Request.Builder()
                    .url(url)
                    .header("User-Agent", UA_MB)
                    .header("Accept", "application/json")
                    .get()
                    .build()
                val body = client.newCall(req).awaitBodyString()
                val arr = JSONObject(body).optJSONArray("recordings")
                    ?: return@runCatching emptyList()
                val out = ArrayList<OnlineResult>(arr.length())
                for (i in 0 until arr.length()) {
                    val o = arr.optJSONObject(i) ?: continue
                    // artist-credit: [{name: "周杰伦", artist: {...}}, ...]
                    val credit = o.optJSONArray("artist-credit")
                    val artistNames = buildString {
                        if (credit != null) {
                            for (j in 0 until credit.length()) {
                                if (isNotEmpty()) append(" / ")
                                append(credit.optJSONObject(j)?.optString("name").orEmpty())
                            }
                        }
                    }
                    // releases[0]：所属专辑（部分录音没有）
                    val rel = o.optJSONArray("releases")?.optJSONObject(0)
                    val relId = rel?.optString("id").orEmpty()
                    val releaseGroup = rel?.optJSONObject("release-group")
                    val firstDate = rel?.optString("date").orEmpty()
                        .ifBlank { rel?.optString("first-release-date").orEmpty() }
                    // 封面走 Cover Art Archive 直连（无 mbid 则为空）
                    val cover = if (relId.isBlank()) "" else
                        "https://coverartarchive.org/release/$relId/front-500"
                    val thumb = if (relId.isBlank()) "" else
                        "https://coverartarchive.org/release/$relId/front-250"
                    out += OnlineResult(
                        title = o.optString("title"),
                        artist = artistNames,
                        album = rel?.optString("title").orEmpty(),
                        year = firstDate.take(4),
                        genre = "",
                        track = "",
                        disc = "",
                        trackCount = 0,
                        discCount = 0,
                        artworkUrl = cover,
                        thumbnailUrl = thumb,
                        // 把 primary-type（Album/Single…）贴在徽标后面
                        source = TagSource.MUSICBRAINZ.label +
                            (releaseGroup?.optString("primary-type")
                                ?.takeIf { it.isNotBlank() }
                                ?.let { " · $it" } ?: ""),
                    )
                }
                out
            }.getOrDefault(emptyList())
        }

    // ------------------------------------------------------------------
    // 工具
    // ------------------------------------------------------------------

    /** 毫秒时间戳 -> 年份字符串（0 或异常返回空串）。 */
    private fun yearFromMillis(millis: Long): String {
        if (millis <= 0) return ""
        return runCatching {
            // publishTime 里偶尔有 0 或负数占位，先过滤再换算
            Instant.ofEpochMilli(millis)
                .atZone(ZoneId.systemDefault())
                .year.toString()
        }.getOrDefault("")
    }

    /**
     * 用 OkHttp 下载封面并解码为 Bitmap（用户点选结果后调用）。
     * 失败返回 null —— 标签照常填入，只是没有新封面。
     */
    suspend fun downloadArtwork(url: String): Bitmap? = withContext(Dispatchers.IO) {
        if (url.isBlank()) return@withContext null
        runCatching {
            val req = Request.Builder()
                .url(url)
                .header("User-Agent", UA_IPHONE)
                .get()
                .build()
            val bytes = client.newCall(req).awaitBytes()
            BitmapFactory.decodeByteArray(bytes, 0, bytes.size)
        }.getOrNull()
    }

    /**
     * 下载选中结果的歌词（LRC 文本，用户点选结果后调用）。
     *
     * 只有网易云 / QQ 结果携带歌词 ID（iTunes / MusicBrainz 无公开歌词接口）。
     * 原文 + 译文按设置里的连接符逐行拼接（对齐参考应用 connectors_lyric_and_tlyric）。
     * 失败 / 无歌词返回空串 —— 标签照常填入，只是歌词留原值。
     * 失败原因写入 [lastLyricError]，UI 可提示，不再静默吞掉。
     */
    var lastLyricError: String = ""
        private set

    suspend fun fetchLyrics(result: OnlineResult): String = withContext(Dispatchers.IO) {
        lastLyricError = ""
        if (result.lyricId.isBlank()) {
            lastLyricError = Strs.get(R.string.lyric_err_no_source, result.source)
            return@withContext ""
        }
        try {
            when (result.lyricSource) {
                "netease" -> {
                    val url = "https://music.163.com/api/song/lyric" +
                        "?id=${result.lyricId}&lv=1&tv=1"
                    val o = JSONObject(neteaseGet(url))
                    val lrc = o.optJSONObject("lrc")?.optString("lyric").orEmpty()
                    val tlrc = o.optJSONObject("tlyric")?.optString("lyric").orEmpty()
                    if (lrc.isBlank()) {
                        lastLyricError = Strs.get(R.string.lyric_err_netease_empty)
                        ""
                    } else mergeTranslation(lrc, tlrc)
                }
                "qq" -> {
                    // nobase64=1 时 lyric 是明文；部分接口版本仍返回 base64，做兜底
                    val url = "https://c.y.qq.com/lyric/fcgi-bin/fcg_query_lyric_new.fcg" +
                        "?songmid=${result.lyricId}&format=json&nobase64=1&g_tk=5381"
                    val req = Request.Builder()
                        .url(url)
                        .header("Referer", "https://y.qq.com/")
                        .header("User-Agent", UA_IPHONE)
                        .get()
                        .build()
                    val o = JSONObject(client.newCall(req).awaitBodyString())
                    val lrc = decodeMaybeBase64(o.optString("lyric"))
                    val tlrc = decodeMaybeBase64(o.optString("trans"))
                    if (lrc.isBlank()) {
                        lastLyricError = Strs.get(R.string.lyric_err_qq_empty, o.optInt("retcode", -1))
                        ""
                    } else mergeTranslation(lrc, tlrc)
                }
                else -> {
                    lastLyricError = Strs.get(R.string.lyric_err_unknown_source, result.lyricSource)
                    ""
                }
            }
        } catch (t: Throwable) {
            lastLyricError = Strs.get(
                R.string.lyric_err_request_failed,
                t.message ?: t.javaClass.simpleName,
            )
            ""
        }
    }

    /** 若字符串不含 LRC 时间戳且像 base64，则解码；否则原样返回。 */
    private fun decodeMaybeBase64(s: String): String {
        val t = s.trim()
        if (t.isEmpty()) return ""
        if (t.contains("[") && t.contains(":")) return t // 已是明文 LRC
        return runCatching {
            String(android.util.Base64.decode(t, android.util.Base64.DEFAULT), Charsets.UTF_8)
        }.getOrDefault(t)
    }

    /**
     * 把译文 LRC 按时间戳逐行拼到原文后面（参考应用同款行为）。
     * 时间戳形如 [mm:ss.xx]；译文缺失的行保持原文不动。
     */
    private fun mergeTranslation(lrc: String, tlrc: String): String {
        val main = lrc.trim()
        val trans = tlrc.trim()
        if (main.isEmpty()) return ""
        if (trans.isEmpty()) return main
        val connector = AppSettingsStore.lyricTranslationConnector
        // 译文按时间戳建索引：[00:12.34] -> 译文文本（可能多个时间戳共享一行）
        val timeRegex = Regex("\\[\\d{2}:\\d{2}(?:[.:]\\d{2,3})?]")
        val transMap = HashMap<String, String>()
        trans.lineSequence().forEach { line ->
            val tags = timeRegex.findAll(line).map { it.value }.toList()
            val text = line.replace(timeRegex, "").trim()
            if (text.isNotEmpty()) tags.forEach { transMap[it] = text }
        }
        if (transMap.isEmpty()) return main
        return main.lineSequence().joinToString("\n") { line ->
            val text = line.replace(timeRegex, "").trim()
            // 元信息行（[ti:…] 等）与空行不拼译文
            if (text.isEmpty() || text.contains(":") && !timeRegex.containsMatchIn(line)) {
                return@joinToString line
            }
            val t = timeRegex.findAll(line).firstNotNullOfOrNull { transMap[it.value] }
            if (t != null && t != text) line + connector + t else line
        }
    }

    /**
     * 从文件名猜测搜索词（参考应用同样先"猜"歌名再搜）：
     *   1. 去掉扩展名；
     *   2. 去掉开头音轨序号（"01." / "01 -" / "01_"）；
     *   3. 下划线换空格。
     * 例："02. 周杰伦 - 晴天.mp3" -> "周杰伦 - 晴天"
     */
    fun guessKeyword(fileName: String): String =
        fileName.substringBeforeLast('.')
            .replace(Regex("^\\d{1,3}[.\\-_ ]+"), "")
            .replace('_', ' ')
            .trim()

    // ------------------------------------------------------------------
    // OkHttp <-> 协程桥接
    // ------------------------------------------------------------------

    /**
     * 把 OkHttp 异步请求包装成挂起函数，返回响应体字符串。
     * 协程取消时同步 cancel() 请求，避免用户快速退出后仍在跑网络。
     */
    private suspend fun Call.awaitBodyString(): String =
        suspendCancellableCoroutine { cont ->
            cont.invokeOnCancellation { runCatching { cancel() } }
            enqueue(object : Callback {
                override fun onFailure(call: Call, e: IOException) {
                    if (cont.isActive) cont.resumeWithException(e)
                }

                override fun onResponse(call: Call, response: Response) {
                    response.use { resp ->
                        if (!resp.isSuccessful) {
                            if (cont.isActive) {
                                cont.resumeWithException(
                                    IllegalStateException(
                                        Strs.get(R.string.http_status_error, resp.code),
                                    )
                                )
                            }
                            return
                        }
                        val text = runCatching { resp.body?.string().orEmpty() }
                        text.onSuccess { if (cont.isActive) cont.resume(it) }
                            .onFailure { if (cont.isActive) cont.resumeWithException(it) }
                    }
                }
            })
        }

    /** 同上，但返回原始字节数组（下载图片用）。 */
    private suspend fun Call.awaitBytes(): ByteArray =
        suspendCancellableCoroutine { cont ->
            cont.invokeOnCancellation { runCatching { cancel() } }
            enqueue(object : Callback {
                override fun onFailure(call: Call, e: IOException) {
                    if (cont.isActive) cont.resumeWithException(e)
                }

                override fun onResponse(call: Call, response: Response) {
                    response.use { resp ->
                        if (!resp.isSuccessful) {
                            if (cont.isActive) {
                                cont.resumeWithException(
                                    IllegalStateException(
                                        Strs.get(R.string.http_status_error, resp.code),
                                    )
                                )
                            }
                            return
                        }
                        val bytes = runCatching { resp.body?.bytes() ?: ByteArray(0) }
                        bytes.onSuccess { if (cont.isActive) cont.resume(it) }
                            .onFailure { if (cont.isActive) cont.resumeWithException(it) }
                    }
                }
            })
        }
}