package myzxapp2.music_editor.data

import android.content.Context
import android.content.SharedPreferences
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue

/**
 * ============================================================================
 * 应用设置存储 —— 复刻参考应用「音乐标签」SettingsActivity 里"有意义"的部分
 * ============================================================================
 *
 * 参考应用用 androidx.preference 的 PreferenceFragment 承载设置项。
 * Compose 项目不需要引入 preference 库，这里用一个极简的「内存 State + 落盘」
 * 单例代替：
 *   - 每个字段都是 Compose 的 MutableState（by mutableStateOf），
 *     界面读到它就会自动重组 —— 改设置立即生效，无需重启；
 *   - 每次 set 同时写进 SharedPreferences，进程重启后恢复。
 *
 * 【复刻了哪些 / 跳过了哪些】
 *   复刻：
 *     - dark_theme（深色主题：跟随系统 / 浅色 / 深色）
 *     - tagsource_itunes_param_country（iTunes 商店地区，直接影响搜索命中率）
 *     - 列表展示偏好（隐藏目录、时长胶囊、封面缩略图）
 *     - lrcfiles_save_directory（歌词文件保存位置）
 *     - connectors_lyric_and_tlyric（原文/译文歌词连接符）
 *   跳过：
 *     - 主题强调色 / 主色（Material You 动态取色已接管，用户明确不需要）
 *     - 音乐搜索源选择（本项目统一"全部源"，用户明确不需要）
 */
object AppSettingsStore {

    /** SharedPreferences 文件名（与目录位置持久化用的 "music_browser" 分开）。 */
    private const val PREFS_NAME = "app_settings"

    private const val KEY_THEME = "theme_mode"
    private const val KEY_HIDDEN = "show_hidden_files"
    private const val KEY_DURATION = "show_duration"
    private const val KEY_ARTWORK = "show_artwork"
    private const val KEY_LOAD_ARTWORK = "load_artwork"
    private const val KEY_ITUNES_COUNTRY = "itunes_country"
    private const val KEY_SCRIM_MODE = "loading_scrim_mode"
    private const val KEY_LOAD_ALL = "load_all_at_once"
    private const val KEY_TRANSLUCENT_TOPBAR = "translucent_top_bar"
    private const val KEY_ALBUM_MODE = "album_mode"
    private const val KEY_ALBUM_COLUMNS = "album_columns"

    private lateinit var prefs: SharedPreferences

    /** 深色主题模式（默认跟随系统）。 */
    var themeMode by mutableStateOf(ThemeMode.FOLLOW_SYSTEM)
        private set

    /** 列表是否显示隐藏文件/目录（以 "." 开头）。 */
    var showHiddenFiles by mutableStateOf(false)
        private set

    /** 列表是否显示时长胶囊。 */
    var showDuration by mutableStateOf(true)
        private set

    /** 列表是否显示封面缩略图（关闭后统一用音符占位）。 */
    var showArtwork by mutableStateOf(true)
        private set

    /**
     * 解析标签时是否真的去读【内嵌封面】（解码 Bitmap）。
     *
     * 与 [showArtwork] 的区别：
     *   - loadArtwork = 关 → 根本不解码封面（省大量 IO + 解码，大目录明显更快）；
     *   - showArtwork = 关 → 照常解码，只是列表上不画出来（编辑页仍能看到封面）。
     * 关掉后编辑页依然会单独解码当前这首的封面（编辑需要预览/保存）。
     */
    var loadArtwork by mutableStateOf(true)
        private set

    /**
     * iTunes 搜索使用的商店地区。
     * "auto" = 依次尝试 tw → hk → us（命中率最高，默认）；
     * 也可固定为某一个地区（对应参考应用的 tagsource_itunes_param_country）。
     */
    var itunesCountry by mutableStateOf("auto")
        private set

    /**
     * 列表加载期间的遮罩方案（见 [ScrimMode]）：
     * 纱幕（默认，性能最稳）/ 高斯模糊（好看但重）/ 不遮罩。
     */
    var loadingScrimMode by mutableStateOf(ScrimMode.TRANSLUCENT)
        private set

    /**
     * 是否【一次性加载全部】音乐文件的标签。
     *
     * - true（默认）：进入目录就把这一层所有音频解析完（老行为）；
     * - false：每次只解析 100 个，列表滑到最底部再解析下一批
     *   —— 超大目录（几百上千首）首屏秒开，内存与 IO 压力都更小。
     *
     * 见 MusicViewModel.PAGE_SIZE / loadMoreMusic()。
     */
    var loadAllAtOnce by mutableStateOf(true)
        private set

    /**
     * 顶栏是否半透明。
     *
     * - true（默认）：顶栏背景用 surfaceContainer.copy(alpha = 0.82f)，列表能滚到
     *   顶栏底下、隔着纱幕透出（当前行为）；
     * - false：顶栏用不透明实色 surfaceContainer，列表不再透出。
     *
     * 注：Compose（minSdk 31）无法做真·毛玻璃顶栏——Modifier.blur / RenderEffect
     * 只能模糊挂载层自身，不能采样背后内容（backdrop blur 需 API 36 的
     * Modifier.hierarchyBackground，与本项目 minSdk 冲突）。故只提供半透明开关，
     * 不做「高斯模糊顶栏」的假实现。
     */
    var translucentTopBar by mutableStateOf(true)
        private set

    /**
     * 专辑模式（默认关）。
     * 开：MusicListScreen 用 LazyVerticalStaggeredGrid 瀑布流卡片展示音乐（封面为主）；
     * 关：使用原有的普通列表（LazyColumn，文件夹行 + 音频行）。
     */
    var albumMode by mutableStateOf(false)
        private set

    /**
     * 专辑模式下的列数（范围 2..4，默认 2，在设置页用滑动条调整）。
     * 持久化，重启后保留。
     */
    var albumColumns by mutableStateOf(2)
        private set

    /**
     * 初始化（幂等）。由 [myzxapp2.music_editor.MusicApplication] 在 onCreate 里调用。
     *
     * @param context 任意 Context（内部只取 applicationContext，不会泄漏 Activity）
     */
    fun init(context: Context) {
        if (::prefs.isInitialized) return
        prefs = context.applicationContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
        // 读盘回填：所有字段恢复上次保存的值
        themeMode = ThemeMode.from(prefs.getString(KEY_THEME, null))
        showHiddenFiles = prefs.getBoolean(KEY_HIDDEN, false)
        showDuration = prefs.getBoolean(KEY_DURATION, true)
        showArtwork = prefs.getBoolean(KEY_ARTWORK, true)
        loadArtwork = prefs.getBoolean(KEY_LOAD_ARTWORK, true)
        itunesCountry = prefs.getString(KEY_ITUNES_COUNTRY, "auto") ?: "auto"
        loadingScrimMode = ScrimMode.from(prefs.getString(KEY_SCRIM_MODE, null))
        loadAllAtOnce = prefs.getBoolean(KEY_LOAD_ALL, true)
        translucentTopBar = prefs.getBoolean(KEY_TRANSLUCENT_TOPBAR, true)
        albumMode = prefs.getBoolean(KEY_ALBUM_MODE, false)
        albumColumns = prefs.getInt(KEY_ALBUM_COLUMNS, 2).coerceIn(2, 4)
    }

    /**
     * 安全落盘：只有 init 被调用过才写盘。
     * （正常路径由 Application.onCreate 保证；这里只是防御，避免
     *  单元测试/预览等极端场景下 lateinit 未初始化直接崩溃）
     */
    private fun persist(block: (SharedPreferences.Editor) -> Unit) {
        if (!::prefs.isInitialized) return
        val editor = prefs.edit()
        block(editor)
        editor.apply()
    }

    // ------------------------------------------------------------------
    // 各个 setter：先更新 Compose State（立即重组），再落盘
    // ------------------------------------------------------------------

    fun applyThemeMode(value: ThemeMode) {
        themeMode = value
        persist { it.putString(KEY_THEME, value.name) }
    }

    fun applyShowHiddenFiles(value: Boolean) {
        showHiddenFiles = value
        persist { it.putBoolean(KEY_HIDDEN, value) }
    }

    fun applyShowDuration(value: Boolean) {
        showDuration = value
        persist { it.putBoolean(KEY_DURATION, value) }
    }

    fun applyShowArtwork(value: Boolean) {
        showArtwork = value
        persist { it.putBoolean(KEY_ARTWORK, value) }
    }

    /** 改「是否加载内嵌封面」后立即重扫当前目录（开关决定要不要解码）。 */
    fun applyLoadArtwork(value: Boolean) {
        loadArtwork = value
        persist { it.putBoolean(KEY_LOAD_ARTWORK, value) }
    }

    fun applyItunesCountry(value: String) {
        itunesCountry = value
        persist { it.putString(KEY_ITUNES_COUNTRY, value) }
    }

    fun applyLoadingScrimMode(value: ScrimMode) {
        loadingScrimMode = value
        persist { it.putString(KEY_SCRIM_MODE, value.name) }
    }

    /** 改「一次性加载全部音乐文件」后需要重新解析才能看到效果，
     * 由调用方（设置页）负责触发重扫当前目录。
     */
    fun applyLoadAllAtOnce(value: Boolean) {
        loadAllAtOnce = value
        persist { it.putBoolean(KEY_LOAD_ALL, value) }
    }

    fun applyTranslucentTopBar(value: Boolean) {
        translucentTopBar = value
        persist { it.putBoolean(KEY_TRANSLUCENT_TOPBAR, value) }
    }

    /** 切换「专辑模式」。仅影响 MusicListScreen 的列表实现方式，无需重扫。 */
    fun applyAlbumMode(value: Boolean) {
        albumMode = value
        persist { it.putBoolean(KEY_ALBUM_MODE, value) }
    }

    /** 设置专辑模式列数（双指捏合调用）。钳制到 2..4 再落盘。 */
    fun applyAlbumColumns(value: Int) {
        val v = value.coerceIn(2, 4)
        albumColumns = v
        persist { it.putInt(KEY_ALBUM_COLUMNS, v) }
    }
}

/**
 * 列表加载期间的遮罩方案（设置页「加载遮罩」三选一）。
 *
 * 文案（名称 + 说明）统一放 res/values/strings.xml，
 * 由 SettingsScreen.kt 里的 labelRes() / subtitleRes() 扩展取，
 * data 层不持有资源 ID、也不依赖 Context。
 */
enum class ScrimMode {
    /**
     * 半透明纱幕：纯色 surface.copy(alpha) 盖一层，
     * GPU 只做一次混合，开销≈0（默认，最稳）。
     * 名称/说明文案在 strings.xml（scrim_translucent / _sub），由 SettingsScreen 取。
     */
    TRANSLUCENT,

    /**
     * RenderEffect 高斯模糊：视觉最好，但列表每帧都要离屏渲染 + 模糊，
     * 大目录滑动会掉帧（minSdk 31，RenderEffect 恰好 API 31+ 可用，无需兼容分支）。
     */
    BLUR,

    /** 不遮罩：列表照常显示，只保留中间的加载面板。 */
    NONE,
    ;

    companion object {
        /** 从持久化的名字安全还原（未知值一律回落到"半透明纱幕"）。 */
        fun from(name: String?): ScrimMode =
            ScrimMode.entries.firstOrNull { it.name == name } ?: TRANSLUCENT
    }
}

/**
 * 深色主题模式（对应参考应用 dark_theme 的 FollowSystem / Off / On 三项）。
 * 显示名在 strings.xml（theme_follow_system / theme_light / theme_dark）。
 */
enum class ThemeMode {
    FOLLOW_SYSTEM,
    LIGHT,
    DARK,
    ;

    companion object {
        /** 从持久化的名字安全还原（未知值一律回落到"跟随系统"）。 */
        fun from(name: String?): ThemeMode =
            ThemeMode.entries.firstOrNull { it.name == name } ?: FOLLOW_SYSTEM
    }
}
