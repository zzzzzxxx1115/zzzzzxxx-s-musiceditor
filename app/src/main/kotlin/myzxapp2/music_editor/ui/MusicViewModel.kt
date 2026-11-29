package myzxapp2.music_editor.ui

import android.app.Application
import android.content.Context
import android.graphics.Bitmap
import android.os.Environment
import android.os.FileObserver
import android.os.Handler
import android.os.Looper
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.async
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import myzxapp2.music_editor.data.DirEntry
import myzxapp2.music_editor.data.EditableTag
import myzxapp2.music_editor.data.MusicFile
import myzxapp2.music_editor.data.MusicRepository
import myzxapp2.music_editor.data.OnlineTagSearch
import myzxapp2.music_editor.data.SaveRequest
import myzxapp2.music_editor.util.LogWriter
import java.io.File

/**
 * ============================================================================
 * 全局 ViewModel —— "目录浏览"模型的状态中枢
 * ============================================================================
 *
 * 与参考应用「音乐标签」的交互完全对齐：
 *   - 启动时读取 SharedPreferences 里记住的上次目录，直接跳回去；
 *     首次使用则从 /sdcard 根目录开始；
 *   - 用户点文件夹 -> [openDirectory] 进入下一层（只列一层，不递归）；
 *   - 每次翻目录都立刻把路径写进 prefs（"翻页面自动保存"）；
 *   - 返回上一层 -> [goUp]（到达存储根后不再向上）；
 *   - 音频文件在后台逐个解析标签/封面，解析好一条替换一条（渐进加载）。
 *
 * 另外承担：当前目录内的搜索过滤、编辑页数据源、保存写回、
 * 在线搜索（网易云 / QQ音乐 / iTunes / MusicBrainz 多源）的状态管理。
 */
class MusicViewModel(app: Application) : AndroidViewModel(app) {

    // ------------------------------------------------------------------
    // 目录位置持久化（"翻页面自动保存，下次启动自动跳转目录"）
    // ------------------------------------------------------------------

    /** 专用 prefs 文件：只存一个 key —— 上次浏览的目录绝对路径。 */
    private val prefs = app.getSharedPreferences("music_browser", Context.MODE_PRIVATE)

    /** prefs 中保存目录路径的 key。 */
    private val KEY_LAST_DIR = "last_dir"

    /** 外部存储根目录（/storage/emulated/0，即 /sdcard）。浏览的最顶层边界。 */
    private val storageRoot: File = Environment.getExternalStorageDirectory()

    // ------------------------------------------------------------------
    // UI 状态
    // ------------------------------------------------------------------

    /** 页面状态机：权限引导 / 目录解析中 / 就绪。 */
    sealed interface UiState {
        /** 缺少"所有文件访问"权限，显示引导卡片。 */
        data object NeedPermission : UiState
        /** 正在列目录 + 解析标签；done/total 驱动波浪进度条。 */
        data class Loading(val done: Int, val total: Int) : UiState
        /** 当前目录加载完成（内容可能为空）。 */
        data object Ready : UiState
    }

    private val _uiState = MutableStateFlow<UiState>(UiState.NeedPermission)
    val uiState: StateFlow<UiState> = _uiState

    /** 当前浏览的目录（顶栏显示路径、返回逻辑判断边界都靠它）。 */
    private val _currentDir = MutableStateFlow(storageRoot)
    val currentDir: StateFlow<File> = _currentDir

    /** 当前目录的原始条目列表（文件夹 + 音频文件，音频渐进补全标签）。 */
    private val _entries = MutableStateFlow<List<DirEntry>>(emptyList())

    /** 当前目录内的过滤关键词（只影响显示，不影响磁盘）。 */
    val query = MutableStateFlow("")

    /** 保存中标志（编辑页保存按钮转圈防重入）。 */
    val saving = MutableStateFlow(false)

    /** 一次性 Snackbar 消息，显示后由 UI 调 [consumeMessage] 清空。 */
    val message = MutableStateFlow<String?>(null)

    // ------------------------------------------------------------------
    // 在线搜索状态（编辑页"联网匹配标签"面板）
    // ------------------------------------------------------------------

    /** 在线搜索进行中。 */
    val onlineSearching = MutableStateFlow(false)

    /** 在线搜索结果（空列表 = 尚未搜索或无结果）。 */
    val onlineResults = MutableStateFlow<List<OnlineTagSearch.OnlineResult>>(emptyList())

    /**
     * 当前选中的数据源（UI 上 FilterChip 一排切换）。
     * ALL = 依次查询全部源并去重合并（默认，第一次总能出结果）。
     */
    val onlineSource = MutableStateFlow(OnlineTagSearch.TagSource.ALL)

    /** 上次搜索的候选关键词组（切源重搜时复用，对齐参考应用换源行为）。 */
    private var lastKeywords: List<String> = emptyList()

    /** 是否已经执行过一次搜索（区分"没搜过"与"搜了没结果"两种空态）。 */
    val onlineSearched = MutableStateFlow(false)

    /** 正在下载某条结果的封面（点选后到填入完成之间）。 */
    val applyingResult = MutableStateFlow(false)

    // ------------------------------------------------------------------
    // 选中结果的"应用"流水线（在 ViewModel 作用域完成全部网络请求）
    // ------------------------------------------------------------------

    /**
     * 一条已完成下载的应用结果（标签草稿 + 封面 + 歌词 + 失败原因）。
     * path 绑定目标文件，编辑页只消费属于自己的那条，防止串页。
     */
    data class AppliedResult(
        val path: String,
        val result: OnlineTagSearch.OnlineResult,
        val tag: EditableTag,
        val artwork: Bitmap?,
        val lyrics: String,
        val lyricError: String,
    )

    /** 已下载完成、等待编辑页消费的结果（常驻 StateFlow，不怕转场时序）。 */
    val appliedResult = MutableStateFlow<AppliedResult?>(null)

    /** 编辑页消费后清空。 */
    fun consumeAppliedResult() { appliedResult.value = null }

    /**
     * 搜索页点选后调用：在 viewModelScope 里【并行】下载封面与歌词，
     * 全部完成后一次性发布 [appliedResult]。
     *
     * 【为什么不在编辑页 LaunchedEffect 里做】
     * pop 转场期间编辑页的 NavBackStackEntry 处于 CREATED 而非 STARTED，
     * collectAsStateWithLifecycle 收不到事件、LaunchedEffect 协程也可能
     * 被转场取消——歌词永远填不进（上一版 bug 根因）。
     * viewModelScope 与页面无关，下载完成才发布，编辑页恢复后直接消费。
     */
    fun applyOnlineResult(path: String, result: OnlineTagSearch.OnlineResult) {
        viewModelScope.launch {
            applyingResult.value = true
            LogWriter.log("APPLY", "点选结果「${result.title} - ${result.artist}」源=${result.source} lyricId=${result.lyricId} lyricSource=${result.lyricSource}")
            val base = findByPath(path)?.tag ?: loadMusicFile(path)?.tag ?: EditableTag()
            val tag = result.toEditableTag(base)
            val lyricsDeferred = async { OnlineTagSearch.fetchLyrics(result) }
            val bmp = OnlineTagSearch.downloadArtwork(result.artworkUrl)
            val lrc = lyricsDeferred.await()
            val err = OnlineTagSearch.lastLyricError
            LogWriter.log("APPLY", "下载完成：封面=${if (bmp != null) "OK" else "无"}，歌词=${if (lrc.isNotBlank()) "OK(${lrc.length}字)" else "空（$err）"}")
            appliedResult.value = AppliedResult(
                path = path,
                result = result,
                tag = if (lrc.isNotBlank()) tag.copy(lyrics = lrc) else tag,
                artwork = bmp,
                lyrics = lrc,
                lyricError = err,
            )
            applyingResult.value = false
        }
    }

    /** 当前目录加载任务句柄：快速连续翻目录时取消旧任务防串页。 */
    private var loadJob: Job? = null

    // ------------------------------------------------------------------
    // 目录监听：往目录里拷进音乐文件后，列表自动出现，无需手动重载
    // ------------------------------------------------------------------

    /** 当前目录的观察者（切换目录时重建）。 */
    private var dirObserver: FileObserver? = null

    /** 防抖 Handler：复制一首歌会连发多个事件，等 600ms 合并处理一次。 */
    private val watchHandler = Handler(Looper.getMainLooper())

    /** 防抖任务本体。 */
    private val watchRefreshTask = Runnable { onDirectoryChanged() }

    /** 关心的事件掩码：新建 / 删除 / 移入 / 写完 / 修改（含目录自身被删移）。 */
    private val WATCH_MASK =
        FileObserver.CREATE or FileObserver.DELETE or FileObserver.DELETE_SELF or
            FileObserver.MOVED_TO or FileObserver.MOVE_SELF or
            FileObserver.CLOSE_WRITE or FileObserver.MODIFY

    /**
     * 把监听切到 dir：先停旧的再开新的。
     * FileObserver（inotify）监听 CREATE/DELETE/MOVED/CLOSE_WRITE/MODIFY。
     * 【兜底】FUSE 模拟存储上个别事件（尤其 MOVED_TO）偶发不上报，
     * 所以应用回前台时 onHostResume 再静默 diff 一次，双保险。
     */
    @Suppress("DEPRECATION")
    private fun startWatching(dir: File) {
        stopWatching()
        if (!dir.isDirectory) return
        runCatching {
            val observer = object : FileObserver(dir.absolutePath, FileObserver.ALL_EVENTS) {
                override fun onEvent(event: Int, path: String?) {
                    // 事件是位标志，可能与 IGNORED 等复合；按掩码判断即可
                    if (event and WATCH_MASK != 0) {
                        watchHandler.postDelayed(watchRefreshTask, 600)
                    }
                }
            }
            observer.startWatching()
            dirObserver = observer
        }.onFailure {
            LogWriter.logError("WATCH 启动失败: ${dir.absolutePath}", it)
        }
    }

    /** 停止并释放当前目录监听。 */
    private fun stopWatching() {
        watchHandler.removeCallbacks(watchRefreshTask)
        dirObserver?.stopWatching()
        dirObserver = null
    }

    /** 回前台兜底：延迟一点（避开恢复动画）再静默 diff 当前目录。 */
    fun onHostResume() {
        watchHandler.removeCallbacks(watchRefreshTask)
        watchHandler.postDelayed(watchRefreshTask, 400)
    }

    /**
     * 目录变化的【静默 diff 刷新】（与 openDirectory 的整页重载区分）：
     *   1. 重列目录，与当前列表比路径集合 + size/lastModified；
     *   2. 完全没变直接返回（FileObserver 对访问时间等也会误报）；
     *   3. 有增删改：未变条目原位复用旧解析结果（列表不闪、滚动不乱），
     *      仅新增/变化的文件重新解析。
     */
    private fun onDirectoryChanged() {
        val dir = _currentDir.value
        // 目录本体被删/移走：停止监听（用户导航会重新 startWatching）
        if (!dir.isDirectory) { stopWatching(); return }
        // 【关键】整页加载还在跑时不要插手：冷启动时 DisposableEffect 里
        // addObserver 会立即补发一次 onResume → 这里若 cancel 掉 loadJob，
        // 又因"目录没变化"提前返回，uiState 就永久停在 Loading(n, total)
        //（现象：重启软件后卡在 8/651，重进目录才正常）。
        if (loadJob?.isActive == true) {
            // 加载期收到的变化不能丢：稍后再试一次
            watchHandler.postDelayed(watchRefreshTask, 1200)
            return
        }
        viewModelScope.launch {
            val listed = MusicRepository.listDirectory(dir)
            val oldMap = _entries.value.associateBy { it.file.absolutePath }

            // ---- 变化检测 ----
            val pathsChanged = listed.size != oldMap.size ||
                listed.any { it.file.absolutePath !in oldMap }
            var contentChanged = false
            if (!pathsChanged) {
                for (e in listed) {
                    if (e.isDirectory) continue
                    val m = oldMap[e.file.absolutePath]?.music ?: continue
                    if (m.sizeBytes != e.file.length() ||
                        m.lastModified != e.file.lastModified()
                    ) { contentChanged = true; break }
                }
            }
            if (!pathsChanged && !contentChanged) return@launch
            LogWriter.log("WATCH", "检测到目录变化，静默刷新：${dir.absolutePath}（${oldMap.size} -> ${listed.size}）")

            // ---- diff 上屏：未变条目复用旧 music（不闪）----
            val acc = listed.map { e ->
                if (e.isDirectory) e
                else {
                    val prev = oldMap[e.file.absolutePath]?.music
                    if (prev != null && prev.sizeBytes == e.file.length() &&
                        prev.lastModified == e.file.lastModified()
                    ) e.copy(music = prev) else e
                }
            }.toMutableList()
            _entries.value = acc
            // 仅解析"还没有结果"的行（新增文件 / 内容变过的文件）
            val parseIdx = acc.withIndex()
                .filter { !it.value.isDirectory && it.value.music == null }
                .map { it.index }
            if (parseIdx.isEmpty()) { _uiState.value = UiState.Ready; return@launch }
            var lastFlush = 0L
            var done = 0
            parseIdx.chunked(8).forEach { batch ->
                val results = MusicRepository.readMusicFiles(batch.map { acc[it].file })
                batch.forEachIndexed { i, idx -> acc[idx] = acc[idx].copy(music = results[i]) }
                done += batch.size
                val now = android.os.SystemClock.elapsedRealtime()
                if (done == batch.size || done == parseIdx.size || now - lastFlush >= 200L) {
                    lastFlush = now
                    _entries.value = acc.toList()
                }
            }
            _uiState.value = UiState.Ready
        }
    }

    override fun onCleared() {
        stopWatching()
        super.onCleared()
    }

    /**
     * 过滤后的可见条目：
     *   - 关键词为空 -> 全部显示；
     *   - 有关键词   -> 文件夹按名称匹配；音频按 标题/艺术家/专辑/文件名 匹配。
     * 排序保持仓库层给定的"文件夹在前 + 名称字典序"。
     */
    val visibleEntries: StateFlow<List<DirEntry>> =
        combine(_entries, query) { entries, q ->
            if (q.isBlank()) entries else entries.filter { e ->
                if (e.isDirectory) {
                    e.file.name.contains(q, ignoreCase = true)
                } else {
                    val m = e.music
                    listOf(
                        e.file.name,
                        m?.displayTitle ?: "",
                        m?.displayArtist ?: "",
                        m?.displayAlbum ?: "",
                    ).any { it.contains(q, ignoreCase = true) }
                }
            }
        }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    init {
        // 启动即检查权限；有权限则恢复上次目录
        refreshPermissionAndRestore()
    }

    // ------------------------------------------------------------------
    // 权限 & 目录恢复
    // ------------------------------------------------------------------

    /**
     * 检查"所有文件访问"权限；通过后恢复上次浏览的目录。
     * 授权页返回时 MainActivity 会在 onResume 再调一次本方法。
     */
    fun refreshPermissionAndRestore() {
        if (!Environment.isExternalStorageManager()) {
            _uiState.value = UiState.NeedPermission
            return
        }
        // 读取记住的目录；无效（被删/不再是目录/越出存储根）则回落根目录
        val saved = prefs.getString(KEY_LAST_DIR, null)
        val target = saved?.let { File(it) }
            ?.takeIf { it.isDirectory && it.absolutePath.startsWith(storageRoot.absolutePath) }
            ?: storageRoot
        openDirectory(target)
    }

    // ------------------------------------------------------------------
    // 目录导航
    // ------------------------------------------------------------------

    /**
     * 进入指定目录（点文件夹 / 启动恢复 / 刷新都走这里）。
     *
     * 流程：
     *   1. 立刻持久化路径（翻页面自动保存）；
     *   2. 取消上一个未完成的加载任务（防快速点击串页）；
     *   3. listDirectory 列出这一层 -> 先上屏（音频暂用文件名兜底）；
     *   4. 后台分批并发解析音频标签，解析好一批替换一批（渐进加载）。
     *
     * 【无缓存】每次进目录都重新解析（已按用户要求移除标签内存缓存）。
     *
     * @param keepQuery true = 保留当前过滤词（目录监听静默刷新用）。
     */
    fun openDirectory(dir: File, keepQuery: Boolean = false) {
        // ---- 翻页面自动保存：立即写入 prefs，下次启动直接回到这里 ----
        prefs.edit().putString(KEY_LAST_DIR, dir.absolutePath).apply()
        _currentDir.value = dir
        if (!keepQuery) query.value = "" // 换目录时清空过滤词，避免"看起来目录是空的"错觉
        // ---- 目录监听：切换/刷新目录时把 FileObserver 挪到新目录 ----
        startWatching(dir)

        loadJob?.cancel()
        loadJob = viewModelScope.launch {
            _uiState.value = UiState.Loading(0, 0)
            // 第一步：只列这一层（毫秒级，不递归）
            val entries = MusicRepository.listDirectory(dir)
            _entries.value = entries
            val audioIndexes = entries.withIndex().filter { !it.value.isDirectory }.map { it.index }
            if (audioIndexes.isEmpty()) {
                _uiState.value = UiState.Ready
                return@launch
            }
            // 第二步：分批并发解析音频标签，边解析边上屏
            _uiState.value = UiState.Loading(0, audioIndexes.size)
            val acc = entries.toMutableList()
            // 【性能】按时间节流刷新 + 8 条一批并发读取：
            // 原来逐条串行读（MP4 每条都要起 MediaMetadataRetriever），
            // 加载期长、全列表刷新次数多，滑动必卡。现在一批 8 条
            // 并发读（仓库内部再 4 路并发 IO），最多每 200ms 上屏一次。
            var lastFlush = 0L
            var doneCount = 0
            audioIndexes.chunked(8).forEach { batch ->
                val results = MusicRepository.readMusicFiles(
                    batch.map { entries[it].file }
                )
                batch.forEachIndexed { i, idx ->
                    acc[idx] = acc[idx].copy(music = results[i])
                }
                doneCount += batch.size
                val now = android.os.SystemClock.elapsedRealtime()
                if (doneCount == batch.size ||
                    doneCount == audioIndexes.size ||
                    now - lastFlush >= 200L
                ) {
                    lastFlush = now
                    _entries.value = acc.toList()
                    _uiState.value = UiState.Loading(doneCount, audioIndexes.size)
                }
            }
            _uiState.value = UiState.Ready
            LogWriter.log("DIR", "目录加载完成：${dir.absolutePath}，音乐 ${audioIndexes.size} 首")
        }
    }

    /** 返回上一层目录；已在存储根则返回 false（Activity 据此决定是否退出应用）。 */
    fun goUp(): Boolean {
        val cur = _currentDir.value
        if (cur.absolutePath == storageRoot.absolutePath) return false
        val parent = cur.parentFile ?: return false
        // 防御：父目录必须仍在存储范围内
        if (!parent.absolutePath.startsWith(storageRoot.absolutePath)) return false
        openDirectory(parent)
        return true
    }

    /** 是否已处于存储根（列表页据此把"返回箭头"换成"退出"语义）。 */
    fun isAtRoot(): Boolean = _currentDir.value.absolutePath == storageRoot.absolutePath

    /** 重新加载当前目录（菜单「重新加载」）：重新列目录 + 解析全部标签。 */
    fun refresh() = openDirectory(_currentDir.value)

    // ------------------------------------------------------------------
    // 编辑页数据 & 保存
    // ------------------------------------------------------------------

    /** 按路径查找音频条目（编辑页数据源）。 */
    fun findByPath(path: String): MusicFile? =
        _entries.value.firstOrNull { !it.isDirectory && it.file.absolutePath == path }?.music

    /**
     * 直接按路径从磁盘读取一首歌（编辑页兜底）。
     *
     * 【为什么需要它】列表里的条目是「渐进解析」的：用户可能在标签还没解析完
     * （music == null）时就点进了编辑页；也可能该文件恰好读取失败。
     * 此时编辑页不能直接退出/显示空白，而是自己再读一次磁盘，
     * 保证「已经编辑过的文件」也能正常显示原有标签。
     */
    suspend fun loadMusicFile(path: String): MusicFile? {
        val file = File(path)
        if (!file.isFile) return null
        return MusicRepository.readMusicFile(file)
    }

    /**
     * 删除文件（列表长按菜单）。成功后从当前列表移除该条目。
     * @return true=删除成功
     */
    fun deleteFile(path: String, onDone: (Boolean) -> Unit = {}) {
        viewModelScope.launch {
            val target = _entries.value.firstOrNull { it.file.absolutePath == path }?.file
                ?: File(path)
            val ok = MusicRepository.deleteFile(getApplication(), target)
            if (ok) {
                // 原地移除该条目（不重新列目录，保持滚动位置）
                _entries.update { list -> list.filter { it.file.absolutePath != path } }
                message.value = "已删除「${target.name}」"
            } else {
                message.value = "删除失败：${target.name}"
            }
            onDone(ok)
        }
    }

    /**
     * 重命名文件（列表长按菜单）。成功后用新路径重新读取并替换该条目。
     * @return true=重命名成功
     */
    fun renameFile(path: String, newName: String, onDone: (Boolean) -> Unit = {}) {
        val name = newName.trim()
        if (name.isBlank() || name.contains('/')) {
            message.value = "文件名无效"
            onDone(false)
            return
        }
        viewModelScope.launch {
            val old = _entries.value.firstOrNull { it.file.absolutePath == path }?.file
                ?: File(path)
            val renamed = MusicRepository.renameFile(old, name)
            if (renamed == null) {
                message.value = "重命名失败（同名文件已存在或无权限）"
                onDone(false)
                return@launch
            }
            // 重新解析新路径的标签，替换列表里那一条
            val updated = MusicRepository.readMusicFile(renamed)
            _entries.update { list ->
                list.map { e ->
                    if (!e.isDirectory && e.file.absolutePath == path) {
                        e.copy(file = renamed, music = updated)
                    } else {
                        e
                    }
                }
            }
            message.value = "已重命名为「${renamed.name}」"
            onDone(true)
        }
    }

    /**
     * 保存标签到文件；成功后原地替换条目（封面/标题立即刷新）并弹消息。
     * @param onSaved 成功回调（编辑页返回浏览页）。
     */
    fun save(path: String, request: SaveRequest, onSaved: () -> Unit) {
        if (saving.value) return
        viewModelScope.launch {
            saving.value = true
            runCatching {
                MusicRepository.saveMusicFile(getApplication(), path, request)
            }.onSuccess { updated ->
                LogWriter.log("SAVE", "保存成功：$path（歌词 ${request.tag.lyrics.length} 字，封面 ${if (request.newArtwork != null) "新" else if (request.removeArtwork) "删除" else "保留"}）")
                // 原地替换：只更新这一条，不重新列目录（保持滚动位置）
                _entries.update { list ->
                    list.map { e ->
                        if (!e.isDirectory && e.file.absolutePath == path) e.copy(music = updated) else e
                    }
                }
                message.value = "已保存「${updated.displayTitle}」"
                onSaved()
            }.onFailure { e ->
                LogWriter.logError("SAVE 失败：$path", e)
                message.value = "保存失败：${e.message ?: e.javaClass.simpleName}"
            }
            saving.value = false
        }
    }

    // ------------------------------------------------------------------
    // 在线搜索（参考应用"搜索音乐直接填入信息"）
    // ------------------------------------------------------------------

    /**
     * 用关键词搜索在线标签源。编辑页打开时会自动用
     * "现有标题/文件名猜测词" 调一次；用户也可手动改词重搜。
     */
    fun searchOnline(keyword: String) = searchOnline(listOf(keyword))

    /**
     * 多组候选词依次搜索（参考应用逻辑：标题+艺术家 → 专辑+艺术家 → 专辑名 → 文件名猜测）。
     * 第一组命中即停，避免"标题写错就永远搜不到"的问题。
     * 用当前选中的数据源（[onlineSource]）。
     */
    fun searchOnline(keywords: List<String>) {
        if (onlineSearching.value) return
        // 记住这次的关键词组，切数据源时直接复用
        lastKeywords = keywords.filter { it.isNotBlank() }
        viewModelScope.launch {
            onlineSearching.value = true
            onlineSearched.value = false
            onlineResults.value = OnlineTagSearch.searchSongsSmart(
                keywords, onlineSource.value,
            )
            onlineSearched.value = true
            onlineSearching.value = false
        }
    }

    /**
     * 切换数据源并立即用上次的关键词组重搜。
     * 对应参考应用搜索页顶部"数据源"下拉的行为。
     */
    fun selectSource(source: OnlineTagSearch.TagSource) {
        if (onlineSource.value == source) return
        onlineSource.value = source
        // 用上次关键词组按新源重搜；没有关键词则等用户手动输入
        if (lastKeywords.isNotEmpty()) {
            if (onlineSearching.value) return
            viewModelScope.launch {
                onlineSearching.value = true
                onlineSearched.value = false
                onlineResults.value = OnlineTagSearch.searchSongsSmart(
                    lastKeywords, source,
                )
                onlineSearched.value = true
                onlineSearching.value = false
            }
        }
    }

    /** 清空在线搜索状态（离开编辑页时调用，避免下个文件看到旧结果）。 */
    fun resetOnlineSearch() {
        onlineResults.value = emptyList()
        onlineSearched.value = false
    }

    /** Snackbar 显示后清空一次性消息。 */
    fun consumeMessage() { message.value = null }
}