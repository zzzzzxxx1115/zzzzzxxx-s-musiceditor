package myzxapp2.music_editor.data

import android.content.Context
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.Request
import org.json.JSONArray
import org.json.JSONObject

/**
 * ============================================================================
 * 版本更新检查 —— GitHub Releases（只取最新一条）
 * ============================================================================
 *
 * 用 GitHub 官方 REST 接口 `releases/latest`，它天然只返回最新 release，
 * 不需要拉全列表再排序。复用 [OnlineTagSearch.client] 的单例 OkHttpClient，
 * 避免为一次查询再建一套连接池。
 *
 * 本类只负责“版本信息”（tag / 页面地址 / 发布日期 / 是否更新），
 * 不解析、不保存 APK 直链 —— 用户点“下载/查看”时一律跳 release 页面。
 *
 * 接口返回结构（节选）：
 *   {
 *     "tag_name": "1.1_beta_20261129_115801",
 *     "html_url": "https://github.com/.../releases/tag/1.1_beta_20261129_115801",
 *     "published_at": "2026-11-29T12:40:51Z"
 *   }
 * ============================================================================
 */
object UpdateChecker {

    /** 仓库 Releases 页（接口异常时的兜底跳转地址）。 */
    const val RELEASES_PAGE =
        "https://github.com/zzzzzxxx1115/zzzzzxxx-s-musiceditor/releases"

    private const val REPO_API =
        "https://api.github.com/repos/zzzzzxxx1115/zzzzzxxx-s-musiceditor"

    /** 只返回最新一条正式版；若仓库最新那条是 prerelease，它会 404。 */
    private const val LATEST_API = "$REPO_API/releases/latest"

    /** 兜底：取 releases 列表的第一条（GitHub 按创建时间倒序，即最新）。 */
    private const val LIST_API = "$REPO_API/releases?per_page=1"

    /** GitHub API 要求携带 User-Agent，缺失会被拒（403）。 */
    private const val UA = "zzzzzxxx-musiceditor/1.0 (Android)"

    /**
     * 一条最新 release 的展示信息。
     * 不再持有 APK 直链 —— 跳转一律走 [pageUrl]。
     */
    data class LatestRelease(
        val tag: String,          // 版本标识，与 versionName 同格式
        val pageUrl: String,      // release 页面（人看的）
        val publishedDate: String, // 已裁剪成 yyyy-MM-dd
    )

    /** 本机构建出来的版本名（与 build.gradle.kts 里的 versionName 一致）。 */
    fun currentVersion(context: Context): String = runCatching {
        val info = context.packageManager
            .getPackageInfo(context.packageName, 0)
        info.versionName ?: ""
    }.getOrDefault("")

    /**
     * 拉取最新 release。
     * 返回 [Result]：成功给数据，失败给异常（UI 侧显示“检查失败”）。
     *
     * 先打 `releases/latest`；该接口只认正式版，若仓库最新一条被标成
     * prerelease 就会 404，此时退回 `releases?per_page=1` 取列表首条。
     */
    suspend fun fetchLatest(): Result<LatestRelease> = withContext(Dispatchers.IO) {
        runCatching {
            requestLatest(LATEST_API)
                ?: requestLatest(LIST_API)
                ?: throw IllegalStateException("no release found")
        }
    }

    /** 请求指定接口，解析不出 tag 时返回 null（交给下一个候选接口）。 */
    private fun requestLatest(url: String): LatestRelease? {
        val req = Request.Builder()
            .url(url)
            .header("Accept", "application/vnd.github+json")
            .header("User-Agent", UA)
            .get()
            .build()
        return OnlineTagSearch.client.newCall(req).execute().use { resp ->
            if (!resp.isSuccessful) return@use null
            val body = resp.body?.string().orEmpty()
            if (body.isBlank()) return@use null
            // 单对象接口返回 {}，列表接口返回 [{}]，这里统一成“第一个对象”
            val o = when (body.trimStart().first()) {
                '[' -> JSONArray(body).optJSONObject(0)
                else -> JSONObject(body)
            } ?: return@use null
            parse(o)
        }
    }

    /** release JSON -> [LatestRelease]；缺 tag_name 视为无效，返回 null。 */
    private fun parse(o: JSONObject): LatestRelease? {
        val tag = o.optString("tag_name")
        if (tag.isBlank()) return null
        return LatestRelease(
            tag = tag,
            pageUrl = o.optString("html_url").ifBlank { RELEASES_PAGE },
            publishedDate = o.optString("published_at").take(10),
        )
    }

    // ------------------------------------------------------------------
    // 版本比较
    // ------------------------------------------------------------------

    /** 开头的数字版本号，如 "1.1_beta_2026..." -> [1, 1]。 */
    private val NUM_PREFIX = Regex("^\\s*[vV]?(\\d+(?:\\.\\d+)*)")

    /** 构建时间戳段，如 20261129_115801，等宽所以字典序 == 数值序。 */
    private val BUILD_STAMP = Regex("\\d{8}_\\d{6}")

    private fun numParts(s: String): List<Int> =
        NUM_PREFIX.find(s)?.groupValues?.get(1)
            ?.split('.')?.map { it.toIntOrNull() ?: 0 }
            ?: emptyList()

    /**
     * 判断 [latest] 是否比 [current] 更新。
     *   1. 先比点分版本号（1.2 > 1.1）；
     *   2. 版本号相同再比构建时间戳（本项目 versionName 形如 1.1_beta_yyyyMMdd_HHmmss）；
     *   3. 两者都取不到时间戳时保守判定为“已最新”，避免误报红点。
     */
    fun isNewer(latest: String, current: String): Boolean {
        val a = numParts(latest)
        val b = numParts(current)
        val size = maxOf(a.size, b.size)
        for (i in 0 until size) {
            val x = a.getOrElse(i) { 0 }
            val y = b.getOrElse(i) { 0 }
            if (x != y) return x > y
        }
        val lt = BUILD_STAMP.find(latest)?.value ?: ""
        val ct = BUILD_STAMP.find(current)?.value ?: ""
        if (lt.isNotEmpty() && ct.isNotEmpty()) return lt > ct
        return false
    }
}