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
import myzxapp2.music_editor.data.AppSettingsStore
import myzxapp2.music_editor.data.DirEntry
import myzxapp2.music_editor.data.EditableTag
import myzxapp2.music_editor.data.MusicFile
import myzxapp2.music_editor.data.MusicRepository
import myzxapp2.music_editor.data.OnlineTagSearch
import myzxapp2.music_editor.R
import myzxapp2.music_editor.data.SaveRequest
import myzxapp2.music_editor.util.LogWriter
import myzxapp2.music_editor.util.Strs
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
    // 分享缓存目录（由 MainActivity 注入）
    // ------------------------------------------------------------------

    /**
     * 分享缓存目录的绝对路径（= cacheDir/shared_incoming）。
     *
     * 【用途】分享进来的 content:// 文件会被拷到这里，然后列表跳到这个目录、
     * 编辑页打开副本。用户在编辑页按返回时，MusicListScreen/MainActivity
     * 需要知道"当前目录是分享副本目录"，以便走"finish + 重启 Activity"路径，
     * 恢复到"上次启动目录"而不是继续留在缓存目录里。
     *
     * 由 MainActivity.onCreate 里调用 setSharedIncomingDir 注入（因为 ViewModel
     * 拿不到 cacheDir，那是 Activity/Context 的东西）。
     */
    private var sharedIncomingDirPath: String? = null

    /** MainActivity 注入分享缓存目录的绝对路径。 */
    fun setSharedIncomingDir(path: String?) {
        sharedIncomingDirPath = path
    }

    /**
     * 当前浏览目录是否就是分享缓存目录。
     * 用于"从编辑页返回"与"系统返回键"判断，避免用户被困在缓存目录。
     */
    fun isInSharedIncomingDir(): Boolean {
        val root = sharedIncomingDirPath ?: return false
        return _currentDir.value.absolutePath == root
    }

    /**
     * 「上次启动目录」的绝对路径：即 prefs 里 KEY_LAST_DIR 记录的值。
     * 无记录 / 记录无效（被删/不再是目录/越出存储根）时回落到存储根。
     *
     * 方案 B 里被 MainActivity 用于重启 Activity 时携带 restore_dir。
     */
    fun lastLaunchDirPath(): String {
        val saved = prefs.getString(KEY_LAST_DIR, null)
        val f = saved?.let { File(it) }
        return if (f != null && f.isDirectory &&
            f.absolutePath.startsWith(storageRoot.absolutePath)
        ) f.absolutePath
        else storageRoot.absolutePath
    }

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

    /**
     * 允许上屏的【音频条目数】上限（分页游标）。
     *
     * - 设置里「一次性加载全部」= 开 → Int.MAX_VALUE（不分页）；
     * - 关 → 从 [PAGE_SIZE] 起步，滑到底部由 [loadMoreMusic] 每次 +PAGE_SIZE。
     * 文件夹不计入，永远全部显示。
     */
    private val _audioLimit = MutableStateFlow(Int.MAX_VALUE)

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

    // ---- 搜索结果的分批上屏 ----
    //
    // 一次搜索可能命中几十条（多源合并 + 同名的 Live/不同专辑版本）。
    // 一次性全丢给 LazyColumn：所有卡片同时组合、封面全部并发下载，
    // 首帧明显卡顿。这里用"批次游标"只放行前 N 条，滑到底部再 +1 批
    // （策略与主目录列表的分页一致）。

    /** 已放行上屏的搜索结果条数（游标）。UI 用它对 [onlineResults] 取前缀。 */
    private val _onlineVisible = MutableStateFlow(ONLINE_PAGE_SIZE)
    val onlineVisibleCount: StateFlow<Int> = _onlineVisible

    /** 是否还有未上屏的搜索结果（决定列表底部要不要挂"加载更多"）。 */
    val hasMoreOnlineResults: StateFlow<Boolean> =
        combine(onlineResults, _onlineVisible) { list, n -> list.size > n }
            .stateIn(viewModelScope, SharingStarted.Eagerly, false)

    /** 滑到底部：放行下一批搜索结果。 */
    fun loadMoreOnlineResults() {
        val total = onlineResults.value.size
        if (_onlineVisible.value >= total) return
        _onlineVisible.update { it + ONLINE_PAGE_SIZE }
    }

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
            val allAudio = acc.withIndex().filter { !it.value.isDirectory }.map { it.index }
            // 【分页模式】磁盘变了要重算快照与游标：只解析已放行范围内的行
            if (!AppSettingsStore.loadAllAtOnce) {
                val limit = _audioLimit.value
                var seen = 0
                // 只补"已放行范围内、且还没有解析结果"的行
                val inPage = acc.withIndex()
                    .filter { !it.value.isDirectory }
                    .filter { seen++; seen <= limit }
                    .map { it.index }
                    .filter { acc[it].music == null }
                pagedEntries = acc
                allAudioIndexes = allAudio
                parsedCount = minOf(limit, allAudio.size)
                parseWithin(inPage)
                refreshHasMore()
                _uiState.value = UiState.Ready
                return@launch
            }
            val parseIdx = allAudio.filter { acc[it].music == null }
            if (parseIdx.isEmpty()) { _uiState.value = UiState.Ready; return@launch }
            pagedEntries = acc
            parseWithin(parseIdx)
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
        combine(_entries, query, _audioLimit) { entries, q, limit ->
            if (q.isBlank()) {
                // 分页模式：只放行前 limit 条音频（文件夹不受限）
                if (limit == Int.MAX_VALUE) entries
                else {
                    var audioSeen = 0
                    entries.filter { e ->
                        if (e.isDirectory) true
                        else { audioSeen++; audioSeen <= limit }
                    }
                }
            } else entries.filter { e ->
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

    /**
     * 分享入口：从其它应用收到音乐文件后，跳到该文件所在的目录。
     *
     * 与普通 openDirectory 的唯一区别：分享落地【不写 prefs】——用户并没有
     * 主动浏览这个目录，把它记成"上次目录"会让下次启动跳到用户没去过的位置，
     * 违背"记住上次浏览目录"的语义；用户之后手动翻页时再由 openDirectory 接管。
     *
     * 权限门槛由调用方（MainActivity.handleSharedMusic）先行判定：
     * 外部存储路径无 MANAGE_EXTERNAL_STORAGE 时直接跳过，本方法不再重复检查。
     */
    fun acceptSharedFile(dir: File) {
        if (!dir.isDirectory) return
        // ---- 分享落地：只上屏，不写 prefs（不污染"上次浏览目录"）----
        _currentDir.value = dir
        query.value = ""
        startWatching(dir)
        loadJob?.cancel()
        // 目录换代：让上一目录遗留的分页协程自行退出（见 dirGen 说明）
        dirGen++
        allAudioIndexes = emptyList()
        pagedEntries = emptyList()
        parsedCount = 0
        _audioLimit.value = Int.MAX_VALUE
        _hasMore.value = false
        _pagedStat.value = null
        _loadingMore.value = false
        loadJob = viewModelScope.launch {
            _uiState.value = UiState.Loading(0, 0)
            val entries = MusicRepository.listDirectory(dir)
            _entries.value = entries
            val audioIndexes = entries.withIndex().filter { !it.value.isDirectory }.map { it.index }
            if (audioIndexes.isEmpty()) {
                _uiState.value = UiState.Ready
                return@launch
            }
            allAudioIndexes = audioIndexes
            pagedEntries = entries
            val paged = !AppSettingsStore.loadAllAtOnce
            _audioLimit.value = if (paged) PAGE_SIZE else Int.MAX_VALUE
            parseUpTo(if (paged) PAGE_SIZE else audioIndexes.size)
            refreshHasMore()
            LogWriter.log(
                "DIR",
                "分享落地目录：${dir.absolutePath}，音乐 ${audioIndexes.size} 首",
            )
        }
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
        // 目录换代：让上一目录遗留的分页协程自行退出（见 dirGen 说明）
        dirGen++
        // 换目录先重置分页状态
        allAudioIndexes = emptyList()
        pagedEntries = emptyList()
        parsedCount = 0
        _audioLimit.value = Int.MAX_VALUE
        _hasMore.value = false
        _pagedStat.value = null
        _loadingMore.value = false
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
            // 记下全量音频索引 + 本次快照，供"滑到底部"续读下一批
            allAudioIndexes = audioIndexes
            pagedEntries = entries
            // 「一次性加载全部」= 开 → 首批即全量（旧行为）；关 → 首批 PAGE_SIZE
            val paged = !AppSettingsStore.loadAllAtOnce
            _audioLimit.value = if (paged) PAGE_SIZE else Int.MAX_VALUE
            parseUpTo(if (paged) PAGE_SIZE else audioIndexes.size)
            refreshHasMore()
            LogWriter.log(
                "DIR",
                "目录加载：${dir.absolutePath}，音乐 ${audioIndexes.size} 首" +
                    if (paged) "（分页模式，首批 ${minOf(PAGE_SIZE, audioIndexes.size)}）" else "（一次性全部）",
            )
        }
    }

    // ------------------------------------------------------------------
    // 分页加载（设置项「一次性加载全部音乐文件」= 关 时生效）
    // ------------------------------------------------------------------

    private companion object {
        /** 分页模式下的单批大小。 */
        const val PAGE_SIZE = 100

        /** 在线搜索结果的单批条数（滑到底部再 +1 批）。 */
        const val ONLINE_PAGE_SIZE = 10
    }

    /** 当前目录里全部音频的下标（进入目录时的快照）。 */
    private var allAudioIndexes: List<Int> = emptyList()

    /** allAudioIndexes 对应的条目快照（解析按它取 File，避免被后续更新干扰）。 */
    private var pagedEntries: List<DirEntry> = emptyList()

    /** 已派发解析的音频条数（分页游标：前 parsedCount 条已处理）。 */
    private var parsedCount = 0

    /**
     * 目录代数：每次 openDirectory 自增。
     *
     * 【为什么需要】[loadMoreMusic] 用的是【独立】协程（不在 loadJob 里），
     * `loadJob?.cancel()` 取消不到它。于是"上一批还在解析时切了目录"会留下
     * 一个孤儿协程：它按旧快照写 _entries / _uiState，还会把已经切到新目录的
     * `_loadingMore` 打成 true 后再也没人置回 —— 表现就是列表底部
     * 「正在加载…」进度条一直挂着不消失。解析循环里用本代数控早退。
     */
    private var dirGen = 0

    private val _loadingMore = MutableStateFlow(false)
    /** 正在加载下一批（列表底部转圈）。 */
    val loadingMore: StateFlow<Boolean> = _loadingMore

    private val _hasMore = MutableStateFlow(false)
    /** 是否还有未加载的分页数据（决定底部提示/监听是否生效）。 */
    val hasMoreMusic: StateFlow<Boolean> = _hasMore
    private val _pagedStat = MutableStateFlow<Pair<Int, Int>?>(null)
    /** 分页统计：已加载条数 / 本目录音频总数；全量模式为 null。 */
    val pagedStat: StateFlow<Pair<Int, Int>?> = _pagedStat

    /**
     * 启动即检查权限；有权限则恢复上次目录。
     *
     * 【必须放在类的最末尾 —— 曾经闪退的根因】
     * Kotlin 的 init 块与属性初始化器是【按源码书写顺序】依次执行的。
     * 本块原先写在 visibleEntries（第 363 行）之后，而下面这几个分页字段
     * （allAudioIndexes / pagedEntries / parsedCount / _loadingMore /
     * _hasMore / _pagedStat）在第 455 行之后才初始化。
     * 于是构造期间 init → refreshPermissionAndRestore() → openDirectory()
     * 里给 `_hasMore.value = false`、`pagedEntries = emptyList()` 赋值时，
     * 这些字段还是 null（MutableStateFlow 主构造器参数被判定"可空接收者"
     * 后不会插 null 检查，直接在 null 上取属性）→
     *   java.lang.NullPointerException: Object.getClass() on null
     *   at MusicViewModel.<init> → 表现为 "Cannot create an instance of
     *   class MusicViewModel"，Activity 还没起就崩 → 闪退。
     *
     * 也正因为崩在构造里，才出现"只有第二次进入才崩"的假象：
     * 无权限时 refreshPermissionAndRestore 提前 return，压根不调
     * openDirectory，所以不会崩；一旦记住权限（或上次目录已写入 prefs），
     * 构造期就会走到那些 null 字段。与 release/混淆无关，debug 同样崩。
     */
    init {
        refreshPermissionAndRestore()
    }

    /**
     * 通用解析循环：解析 [idxList] 里的行（原地补 music），8 条一批并发、
     * 最多每 200ms 上屏一次。openDirectory 的分页路径与目录监听 diff 都用它。
     */
    private suspend fun parseWithin(idxList: List<Int>) {
        if (idxList.isEmpty()) return
        val acc = _entries.value.toMutableList()
        var lastFlush = 0L
        var done = 0
        idxList.chunked(8).forEach { batch ->
            val results = MusicRepository.readMusicFiles(batch.map { acc[it].file })
            batch.forEachIndexed { i, idx -> acc[idx] = acc[idx].copy(music = results[i]) }
            done += batch.size
            val now = android.os.SystemClock.elapsedRealtime()
            if (done == batch.size || done == idxList.size || now - lastFlush >= 200L) {
                lastFlush = now
                _entries.value = acc.toList()
            }
        }
    }

    /** 重算「还有更多」标记。 */
    private fun refreshHasMore() {
        val paged = !AppSettingsStore.loadAllAtOnce
        _hasMore.value = paged && parsedCount < allAudioIndexes.size
        _pagedStat.value =
            if (paged && allAudioIndexes.isNotEmpty()) parsedCount to allAudioIndexes.size else null
    }

    /**
     * 解析到第 [target] 条为止（增量：只补 parsedCount..target 这段）。
     * 沿用既有的「8 条一批并发 + 200ms 节流上屏」策略。
     */
    private suspend fun parseUpTo(target: Int) {
        val entries = pagedEntries
        val total0 = allAudioIndexes.size
        // 本次解析所属的目录代数（进入时快照，循环里比对）
        val gen = dirGen
        val from = parsedCount.coerceIn(0, total0)
        val to = minOf(target, total0)
        if (from >= to) {
            parsedCount = maxOf(parsedCount, to)
            refreshHasMore()
            _uiState.value = UiState.Ready
            return
        }
        // 【封面消失的根因】
        // pagedEntries 是 listDirectory 刚列出的【原始快照】——里面所有音频的
        // music 都是 null，且 openDirectory 赋值后再没同步过解析成果。
        // 原先续载下一批时以它为底（前 100 条全 null），只补 100..200，
        // 末尾又整表覆盖 _entries → 上一批已解析好的标签/封面被抹掉。
        //
        // 修法：仍按【快照的下标】索引（allAudioIndexes 是相对快照的，换底会越界），
        // 但把【当前上屏列表里已解析好的 music】按路径回填到底表上，
        // 这样新批只覆盖自己那一段，之前批次的成果原样保留。
        val parsed = HashMap<String, MusicFile>()
        for (e in _entries.value) {
            if (!e.isDirectory) e.music?.let { parsed[e.file.absolutePath] = it }
        }
        val acc = entries.map { e ->
            if (e.isDirectory) e
            else parsed[e.file.absolutePath]?.let { e.copy(music = it) } ?: e
        }.toMutableList()
        val slice = allAudioIndexes.subList(from, to)
        // 首批由 uiState.Loading 驱动【整屏面板 + 纱幕】；续载由 loadingMore
        // 驱动【整屏面板 + 底部 footer】。两条通道互不重叠，所以 loadingMore
        // 只在续载时置真，避免首批同时出现两处转圈。
        val firstBatch = from == 0
        _loadingMore.value = !firstBatch
        if (firstBatch) _uiState.value = UiState.Loading(0, to)
        var lastFlush = 0L
        var done = 0
        val total = slice.size
        try {
            slice.chunked(8).forEach { batch ->
                // 目录已换代（openDirectory 重入）：旧快照的解析立刻作废，
                // 不再写 _entries / _uiState，避免污染新目录的列表与进度态。
                if (dirGen != gen) return@forEach
                val results = MusicRepository.readMusicFiles(batch.map { entries[it].file })
                batch.forEachIndexed { i, idx -> acc[idx] = acc[idx].copy(music = results[i]) }
                done += batch.size
                val now = android.os.SystemClock.elapsedRealtime()
                if (done == batch.size || done == total || now - lastFlush >= 200L) {
                    lastFlush = now
                    _entries.value = acc.toList()
                    if (firstBatch) _uiState.value = UiState.Loading(done, to)
                    else {
                        // 续载期间实时刷新"已解析/总数"：整屏进度面板与顶栏副标题
                        // 都读这个值，否则续载时面板只能显示上批结束的旧数字。
                        _pagedStat.value = (from + done) to total0
                    }
                }
            }
            // 只有仍属于当前目录时才收尾（否则会把新目录的状态改错）
            if (dirGen == gen) {
                parsedCount = to
                refreshHasMore()
                _uiState.value = UiState.Ready
            }
        } finally {
            // 【关键】无论正常跑完、中途作废还是抛异常，都必须清掉底部转圈标志，
            // 否则 footer 的「正在加载…」会永久残留（本次要修的 bug 之一）。
            // 作废场景不用管：那时 openDirectory 已把 _loadingMore 重置过。
            if (dirGen == gen) _loadingMore.value = false
        }
    }

    /**
     * 列表滑到最底部时由 UI 调用：放行并解析下一批 [PAGE_SIZE] 条。
     * 「一次性加载全部」开着 / 已全部加载 / 正在解析时直接忽略。
     */
    fun loadMoreMusic() {
        if (AppSettingsStore.loadAllAtOnce) return
        // 整屏首批还在跑时不再叠一层分页（防重入；此时 loadingMore 恒为 false）
        if (_uiState.value is UiState.Loading) return
        if (_loadingMore.value) return
        if (parsedCount >= allAudioIndexes.size) return
        _audioLimit.value = _audioLimit.value + PAGE_SIZE
        viewModelScope.launch { parseUpTo(parsedCount + PAGE_SIZE) }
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
        // 编辑页：封面走原始分辨率解码（列表那张 256px 缩略图铺大图会糊）
        return MusicRepository.readMusicFile(file, fullArtwork = true)
    }

    /**
     * 编辑页专用：按路径读内嵌封面的原始分辨率版本。
     *
     * 列表缓存命中时 [MusicFile.artwork] 是批量解码的低质量缩略图，
     * 用它铺顶部大图会模糊，这里单独补一次全尺寸解码。
     */
    suspend fun loadFullArtwork(path: String): Bitmap? =
        MusicRepository.readFullArtwork(File(path))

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
                message.value = Strs.get(R.string.msg_deleted, target.name)
            } else {
                message.value = Strs.get(R.string.msg_delete_failed, target.name)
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
            message.value = Strs.get(R.string.msg_invalid_name)
            onDone(false)
            return
        }
        viewModelScope.launch {
            val old = _entries.value.firstOrNull { it.file.absolutePath == path }?.file
                ?: File(path)
            val renamed = MusicRepository.renameFile(old, name)
            if (renamed == null) {
                message.value = Strs.get(R.string.msg_rename_failed)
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
            message.value = Strs.get(R.string.msg_renamed, renamed.name)
            onDone(true)
        }
    }

    // ------------------------------------------------------------------
    // 长按菜单：按标签规律重命名 / 导出 LRC
    // ------------------------------------------------------------------

    /** 文件名非法字符（FUSE/EXT4 通用黑名单）统一替换为下划线。 */
    private fun sanitizeFileName(raw: String): String = raw
        .map { if (it in charArrayOf('/', '\\', ':', '*', '?', '"', '<', '>', '|')) '_' else it }
        .joinToString("")
        .filter { !it.isISOControl() }
        .trim()
        .trimEnd('.')

    /** 从年份标签里抠出 4 位年份："2023" / "2023-05-01" / "(2023)" / "2023 (Deluxe)" → "2023"。 */
    private val YEAR_RE = Regex("""(19|20)\d{2}""")
    private fun extractYear(raw: String): String = YEAR_RE.find(raw)?.value ?: ""

    /** 剥掉标题末尾已有的「- 年份」尾巴，保证重复点同一条不会叠成「歌-2023-2023」。 */
    private val YEAR_SUFFIX_RE = Regex("""\s*[-–—]\s*(19|20)\d{2}$""")
    private fun stripYearSuffix(title: String): String =
        title.replace(YEAR_SUFFIX_RE, "").trim()

    /**
     * 按标签规律重命名（长按菜单）：把标题改成「歌名-年份」，
     * 先写回标签（TITLE），成功后再把文件名改成同名 .扩展名。
     *
     * 【顺序为什么是先标签后改名】写标签失败就 entirely 不动文件名，
     * 避免出现「文件名带年份、标签不带」这种不一致状态。
     *
     * @param path 目标文件绝对路径
     */
    fun renameByTag(path: String) {
        viewModelScope.launch {
            val file = _entries.value
                .firstOrNull { !it.isDirectory && it.file.absolutePath == path }?.file
                ?: File(path)
            if (!file.isFile) {
                message.value = Strs.get(R.string.msg_rename_tag_no_file)
                return@launch
            }
            // 标签可能还没解析完（列表渐进加载），兜底读一次磁盘
            val music = findByPath(path) ?: MusicRepository.readMusicFile(file)
            val year = extractYear(music.tag.year)
            if (year.isBlank()) {
                message.value = Strs.get(R.string.msg_rename_tag_no_year)
                return@launch
            }
            val rawTitle = music.tag.title.ifBlank { file.nameWithoutExtension }
            val newTitle = "${stripYearSuffix(rawTitle)}-$year"
            val newTag = music.tag.copy(title = newTitle)

            // ---- 1) 写标签 ----
            val saved = runCatching {
                MusicRepository.saveMusicFile(
                    getApplication(), file.absolutePath,
                    SaveRequest(tag = newTag),
                )
            }.onFailure {
                LogWriter.logError("RENAME_BY_TAG 写标签失败：$path", it)
            }.getOrNull()
            if (saved == null) {
                message.value = Strs.get(R.string.msg_rename_tag_failed)
                return@launch
            }

            // ---- 2) 改文件名（同名/无权限则保留标签结果，单独提示）----
            val ext = file.extension
            val desiredName = sanitizeFileName(if (ext.isBlank()) newTitle else "$newTitle.$ext")
            val target = File(file.parentFile, desiredName)
            val renamed = if (target.name == file.name || target.exists()) null
                else runCatching { if (file.renameTo(target)) target else null }.getOrNull()
            val finalFile = renamed ?: file

            // 列表条目就地替换（保持滚动位置）
            val refreshed = if (renamed != null) MusicRepository.readMusicFile(renamed) ?: saved else saved
            _entries.update { list ->
                list.map { e ->
                    if (!e.isDirectory && e.file.absolutePath == path) {
                        e.copy(file = finalFile, music = refreshed)
                    } else e
                }
            }
            message.value = if (renamed != null) {
                Strs.get(R.string.msg_rename_tag_ok, renamed.name)
            } else {
                Strs.get(R.string.msg_rename_tag_tag_only, newTitle)
            }
        }
    }

    /**
     * 导出歌词为 LRC 文件（长按菜单）：把标签里的歌词写到
     * 「同目录 / 歌名.lrc」，成功后把文件交给 [onFile]（由 UI 分享）。
     *
     * 同名 .lrc 已存在时直接覆盖（这是"重新导出"语义，不弹确认）。
     */
    fun exportLrc(path: String, onFile: (File) -> Unit = {}) {
        viewModelScope.launch {
            val file = _entries.value
                .firstOrNull { !it.isDirectory && it.file.absolutePath == path }?.file
                ?: File(path)
            if (!file.isFile) {
                message.value = Strs.get(R.string.msg_rename_tag_no_file)
                return@launch
            }
            val music = findByPath(path) ?: MusicRepository.readMusicFile(file)
            val lyrics = music.tag.lyrics
            if (lyrics.isBlank()) {
                message.value = Strs.get(R.string.msg_export_lrc_empty)
                return@launch
            }
            val title = music.tag.title.ifBlank { file.nameWithoutExtension }
            val safeName = sanitizeFileName(title).ifBlank { file.nameWithoutExtension }
            val lrcFile = File(file.parentFile, "$safeName.lrc")
            // FUSE 存储上，音频目录里的陌生扩展名偶发写不进去（MediaProvider 拒绝
            // → EIO）。失败就退回应用私有目录，至少保证能分享出去。
            val written = runCatching {
                lrcFile.writeText(lyrics, Charsets.UTF_8); lrcFile
            }.getOrNull()?.takeIf { it.isFile }
                ?: runCatching {
                    val dir = getApplication<Application>().getExternalFilesDir(null)
                        ?: getApplication<Application>().filesDir
                    dir.mkdirs()
                    val alt = File(dir, "lrc/$safeName.lrc").apply { parentFile?.mkdirs() }
                    alt.writeText(lyrics, Charsets.UTF_8); alt
                }.onFailure {
                    LogWriter.logError("EXPORT_LRC 写入失败：${lrcFile.absolutePath}", it)
                }.getOrNull()
            if (written == null || !written.isFile) {
                message.value = Strs.get(R.string.msg_export_lrc_failed, lrcFile.name)
                return@launch
            }
            LogWriter.log("EXPORT_LRC", "已输出 ${written.absolutePath}（${lyrics.length} 字）")
            onFile(written)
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
                message.value = Strs.get(R.string.msg_saved, updated.displayTitle)
                onSaved()
            }.onFailure { e ->
                LogWriter.logError("SAVE 失败：$path", e)
                message.value = Strs.get(
                    R.string.msg_save_failed,
                    e.message ?: e.javaClass.simpleName,
                )
            }
            saving.value = false
        }
    }

    // ------------------------------------------------------------------
    // 在线搜索（参考应用"搜索音乐直接填入信息"）
    // ------------------------------------------------------------------

    /**
     * 当前在线搜索任务。
     *
     * 【串歌 bug 的根因与修法】
     * 旧实现开头是 `if (onlineSearching.value) return`：切到另一首歌时
     * 上一首的搜索还在跑 → 新的自动搜索被直接丢弃；随后 resetOnlineSearch
     * 清空列表，而那个"旧协程"晚几百毫秒到几秒才返回，把【上一首的结果】
     * 写进 onlineResults —— 表现就是搜索页永远显示上一首要编辑的歌。
     *
     * 现在改成"新搜索取消旧搜索"：每次调用先 cancel 掉未完成的任务，
     * 被取消的协程不会再写结果（OkHttp 侧也已随协程取消中断请求）。
     */
    private var onlineJob: Job? = null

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
        // 记住这次的关键词组，切数据源时直接复用
        lastKeywords = keywords.filter { it.isNotBlank() }
        searchOnlineNow(lastKeywords)
    }

    /**
     * 切换数据源并立即用上次的关键词组重搜。
     * 对应参考应用搜索页顶部"数据源"下拉的行为。
     */
    fun selectSource(source: OnlineTagSearch.TagSource) {
        if (onlineSource.value == source) return
        onlineSource.value = source
        // 用上次关键词组按新源重搜；没有关键词则等用户手动输入
        if (lastKeywords.isNotEmpty()) searchOnlineNow(lastKeywords)
    }

    /**
     * 在线搜索代数：每次发起 / 重置自增。
     * 旧协程被取消时它的 finally 仍会跑，用代数控住，避免把新搜索的
     * "正在搜索"状态误置回 false（进度条闪一下消失）。
     */
    private var onlineGen = 0

    /** 真正发起搜索：取消旧任务 → 清空旧结果 → 拉新一批。 */
    private fun searchOnlineNow(keywords: List<String>) {
        onlineJob?.cancel()
        val gen = ++onlineGen
        // 新搜索：游标复位到首批
        _onlineVisible.value = ONLINE_PAGE_SIZE
        if (keywords.isEmpty()) {
            onlineResults.value = emptyList()
            onlineSearched.value = false
            onlineSearching.value = false
            return
        }
        onlineResults.value = emptyList()
        onlineSearched.value = false
        onlineJob = viewModelScope.launch {
            onlineSearching.value = true
            try {
                // 结果只属于"发起它的那首歌"：协程若被后续搜索/切歌取消，
                // 这两行赋值根本不会执行。
                onlineResults.value = OnlineTagSearch.searchSongsSmart(
                    keywords, onlineSource.value,
                )
                onlineSearched.value = true
            } finally {
                if (onlineGen == gen) onlineSearching.value = false
            }
        }
    }

    /** 清空在线搜索状态（离开编辑页时调用，避免下个文件看到旧结果）。 */
    fun resetOnlineSearch() {
        onlineJob?.cancel()
        onlineJob = null
        onlineGen++ // 让正在收尾的旧协程不再改 searching 标志
        _onlineVisible.value = ONLINE_PAGE_SIZE
        onlineResults.value = emptyList()
        onlineSearched.value = false
        onlineSearching.value = false
    }

    /** Snackbar 显示后清空一次性消息。 */
    fun consumeMessage() { message.value = null }
}