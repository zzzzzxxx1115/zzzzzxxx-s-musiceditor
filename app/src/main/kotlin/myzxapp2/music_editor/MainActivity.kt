package myzxapp2.music_editor

import android.content.Intent
import android.content.res.Configuration
import android.net.Uri
import android.os.Bundle
import android.os.Environment
import androidx.activity.ComponentActivity
import androidx.activity.compose.BackHandler
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.viewModels
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.LinearOutSlowInEasing
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Snackbar
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.core.splashscreen.SplashScreen.Companion.installSplashScreen
import androidx.lifecycle.DefaultLifecycleObserver
import androidx.lifecycle.LifecycleOwner
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.lifecycleScope
import androidx.navigation.NavType
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.rememberNavController
import androidx.navigation.navArgument
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import myzxapp2.music_editor.ui.MusicViewModel
import myzxapp2.music_editor.ui.screens.MusicListScreen
import myzxapp2.music_editor.ui.screens.OnlineSearchScreen
import myzxapp2.music_editor.ui.screens.SettingsScreen
import myzxapp2.music_editor.ui.screens.TagEditorScreen
import myzxapp2.music_editor.ui.theme.MusicTagEditorTheme
import java.io.File
import java.net.URLDecoder
import java.net.URLEncoder

/**
 * 应用唯一 Activity：承载 Compose 导航图。
 *
 * 页面结构与参考应用一致：
 * - 列表页（对应 MainActivity 的音乐文件列表）
 * - 编辑页（对应 SongDetailActivity 的标签编辑）
 *
 * 页面转场：水平滑动 + 缩放 + 淡入淡出的组合动画，
 * 进入编辑页时列表向左淡出收缩、编辑页从右侧滑入，返回时反向播放。
 *
 * 分享入口（方案 B）：
 *   - onCreate 里把 cacheDir/shared_incoming 注入 ViewModel；
 *   - onCreate / onNewIntent 接收 ACTION_SEND，把文件拷到 cache 或拿真实路径；
 *   - 从编辑页返回时，若当前列表目录仍是分享缓存目录，
 *     则 finish + 重启 Activity（携带 restore_dir），恢复到"上次启动目录"。
 */
class MainActivity : ComponentActivity() {

    // ---- 参考应用 onConfigurationChanged 行为对齐 ----
    // Manifest 声明了 configChanges（orientation|keyboardHidden|screenSize|screenLayout），
    // 旋转时系统不会重建 Activity，而是回调本方法。
    /** 最近一次配置变更（默认中性配置；onCreate 前访问可得空配置对象而非 null）。 */
    private var newConfig: Configuration = Configuration()

    /** 上一次记录的屏幕方向，用于检测旋转。 */
    private var lastOrientation = Configuration.ORIENTATION_UNDEFINED

    /**
     * Activity 级共享 ViewModel（列表页 / 编辑页 / 搜索页同一实例）。
     * 提成成员是为了让 onCreate 里 splash 的 setKeepOnScreenCondition 也能读到
     * uiState；lazy + by viewModels() 保证只创建一次，且与 Compose 侧取到的是同一个。
     */
    private val musicViewModel: MusicViewModel by viewModels()

    /**
     * 分享入口（ACTION_SEND）落地后的【待打开文件路径】。
     *
     * 生命周期：onCreate / onNewIntent 里从 Intent 提取出绝对路径后写入，
     * 列表页首帧渲染完成后由 Compose 侧消费（打开编辑页），消费完置回 null。
     *
     * 关键：必须是 mutableStateOf。否则 onNewIntent（Activity 已在栈中时）
     * 写入的新值不会触发 Compose 重组，热启动分享会"没反应"。
     */
    private var pendingSharedFile by mutableStateOf<String?>(null)

    private companion object {
        /** 方案 B 重启 Activity 时携带"恢复到哪个目录"的 Intent extra。 */
        private const val EXTRA_RESTORE_DIR = "restore_dir"
    }

    override fun onConfigurationChanged(newConfig: Configuration) {
        super.onConfigurationChanged(newConfig)
        this.newConfig = newConfig
        if (this.newConfig.orientation != lastOrientation) {
            lastOrientation = this.newConfig.orientation
        }
    }

    /**
     * 分享入口的【第二入口】：Activity 已经在任务栈里（用户刚切回来）时，
     * 系统不会重建 Activity，而是回调本方法把新 Intent 送进来。
     *
     * 必须显式覆写并调用 setIntent：默认 ComponentActivity 只把 intent 存起来，
     * 不处理；同时要清掉 pendingSharedFile 里的旧值，防止上次的分享重复跳转。
     */
    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        pendingSharedFile = extractSharedMusicPath(intent)
        pendingSharedFile?.let { handleSharedMusic(it) }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        // ---- 启动屏（core-splashscreen）----
        // 必须在 super.onCreate 之前安装；Manifest 的 activity 主题
        // 已是 Theme.AppSplash，splash 结束后自动切回 postSplashScreenTheme。
        val splash = installSplashScreen()
        super.onCreate(savedInstanceState)

        // ---- 分享缓存目录注入：让 ViewModel 能判断"当前是否停在分享副本目录" ----
        musicViewModel.setSharedIncomingDir(
            File(cacheDir, "shared_incoming").absolutePath,
        )

        // ---- 方案 B：从编辑页返回触发的 Activity 重启，携带 restore_dir ----
        // 必须在 setContent 之前执行，这样列表首帧就已经落在恢复目录上。
        intent.getStringExtra(EXTRA_RESTORE_DIR)?.let { dir ->
            val f = File(dir)
            if (f.isDirectory) {
                musicViewModel.openDirectory(f)
            }
            // 清掉 extra，避免系统重建（旋转 / 进程恢复）时二次触发
            intent.removeExtra(EXTRA_RESTORE_DIR)
        }

        // ---- 分享入口：从其它应用接收音乐文件（ACTION_SEND + EXTRA_STREAM）----
        // 处理时机：onCreate（进程初始创建）与 onNewIntent（Activity 已在栈中时）
        // 都会走到 handleSharedMusic。处理完立刻把 ACTION 清掉，避免重复跳转。
        pendingSharedFile = extractSharedMusicPath(intent)
        pendingSharedFile?.let { handleSharedMusic(it) }

        // 保留条件：首批目录还没列出来（初始 NeedPermission / Loading(0,0)）
        // 就一直显示 splash，避免"空列表闪一下再填充"的观感。
        splash.setKeepOnScreenCondition {
            when (val s = musicViewModel.uiState.value) {
                is MusicViewModel.UiState.Loading -> s.total == 0 && s.done == 0
                else -> false
            }
        }

        enableEdgeToEdge()

        setContent {
            MusicTagEditorTheme {
                val navController = rememberNavController()
                // musicViewModel 用的是 Activity 成员（见上方 viewModels() 字段），
                // 这里不再重复 viewModel()，保证 onCreate 的 splash 条件
                // 与界面消费的是同一个实例。
                val snackbarHostState = remember { SnackbarHostState() }

                // 全局一次性消息（保存成功/失败）用 Snackbar 呈现
                val message by musicViewModel.message.collectAsStateWithLifecycle()
                LaunchedEffect(message) {
                    message?.let {
                        snackbarHostState.showSnackbar(it)
                        musicViewModel.consumeMessage()
                    }
                }

                // 从系统授权页返回时重新检查权限；通过后自动恢复上次浏览的目录。
                // 另：每次回前台都静默 diff 一次当前目录（FUSE 上 inotify 偶发漏事件，
                // 这是目录监听的双保险——在别处拷了歌，切回应用就能看到）。
                DisposableEffect(Unit) {
                    val observer = object : DefaultLifecycleObserver {
                        override fun onResume(owner: LifecycleOwner) {
                            if (musicViewModel.uiState.value is MusicViewModel.UiState.NeedPermission) {
                                musicViewModel.refreshPermissionAndRestore()
                            } else {
                                musicViewModel.onHostResume()
                            }
                        }
                    }
                    lifecycle.addObserver(observer)
                    onDispose { lifecycle.removeObserver(observer) }
                }

                Scaffold(
                    snackbarHost = { },
                    containerColor = MaterialTheme.colorScheme.surface,
                    modifier = Modifier.fillMaxSize(),
                ) {
                    // 列表滚动状态提到 NavHost 之外（Activity 组合作用域）持有：
                    // 去编辑页 / 设置页时列表组合被销毁，但 state 实例还在，
                    // 回来重新 attach 就自动停在原位置。
                    val musicListScrollState = rememberLazyListState()

                    Box(Modifier.fillMaxSize()) {
                        NavHost(
                            navController = navController,
                            startDestination = "list",
                            modifier = Modifier.fillMaxSize(),
                            // ====================================================
                            // 全局页面转场（Material 3 Expressive 风格的分层推进）
                            //
                            // 设计要点：
                            // 1. 只让"进入页"做较大位移 + 缩放（前景层）；
                            //    "退出页"只做小幅反向位移 + 轻微缩小 + 快速淡出，
                            //    形成前后景纵深，而不是两边对称乱动；
                            // 2. 进入页位移距离 = 屏宽 1/3，比原来的 1/4 更有推进感；
                            // 3. 缩放从 0.90 起，视觉上像从远处被"推"到眼前；
                            // 4. 曲线用 FastOutSlowInEasing：起步快、收尾极柔和，
                            //    符合 MD3 的 emphasized 减速手感（linear 会显生硬）；
                            // 5. 进入 380ms / 退出 300ms，进入略慢于退出，
                            //    避免"退出的页面还没走完，新页面已经到位"的重叠脏感；
                            // 6. 返回（pop）完全镜像上述逻辑，方向相反。
                            // ====================================================
                            enterTransition = {
                                slideInHorizontally(
                                    animationSpec = tween(380, easing = FastOutSlowInEasing),
                                    initialOffsetX = { full -> full / 3 },
                                ) + scaleIn(
                                    animationSpec = tween(380, easing = FastOutSlowInEasing),
                                    initialScale = 0.90f,
                                ) + fadeIn(tween(260, easing = LinearOutSlowInEasing))
                            },
                            exitTransition = {
                                slideOutHorizontally(
                                    animationSpec = tween(300, easing = FastOutSlowInEasing),
                                    targetOffsetX = { full -> -full / 6 },
                                ) + scaleOut(
                                    animationSpec = tween(300, easing = FastOutSlowInEasing),
                                    targetScale = 0.96f,
                                ) + fadeOut(tween(200))
                            },
                            popEnterTransition = {
                                slideInHorizontally(
                                    animationSpec = tween(380, easing = FastOutSlowInEasing),
                                    initialOffsetX = { full -> -full / 6 },
                                ) + scaleIn(
                                    animationSpec = tween(380, easing = FastOutSlowInEasing),
                                    initialScale = 0.96f,
                                ) + fadeIn(tween(260, easing = LinearOutSlowInEasing))
                            },
                            popExitTransition = {
                                slideOutHorizontally(
                                    animationSpec = tween(300, easing = FastOutSlowInEasing),
                                    targetOffsetX = { full -> full / 3 },
                                ) + scaleOut(
                                    animationSpec = tween(300, easing = FastOutSlowInEasing),
                                    targetScale = 0.90f,
                                ) + fadeOut(tween(200))
                            },
                        ) {
                            // ---- 目录浏览页（文件管理器式主界面） ----
                            composable("list") {
                                // 系统返回键语义 = "上一层目录"：
                                // 能向上就 goUp（并自动持久化新位置）；
                                // 已在存储根 / 停在分享缓存目录则不拦截，交回系统默认行为。
                                // 注意：isAtRoot() / isInSharedIncomingDir() 都不是快照状态，
                                // 必须收集 currentDir 这个 StateFlow 才能让本作用域随目录变化
                                // 重组、重新计算 enabled。
                                val currentDir by musicViewModel.currentDir.collectAsStateWithLifecycle()
                                val inSharedCache = musicViewModel.isInSharedIncomingDir()
                                BackHandler(
                                    enabled = !inSharedCache &&
                                        currentDir.absolutePath !=
                                            Environment.getExternalStorageDirectory().absolutePath,
                                ) {
                                    musicViewModel.goUp()
                                }

                                MusicListScreen(
                                    viewModel = musicViewModel,
                                    listState = musicListScrollState,
                                    onOpenFile = { path ->
                                        // 路径含 / 等字符，URL 编码后作为导航参数
                                        val encoded = URLEncoder.encode(path, "UTF-8")
                                        navController.navigate("editor/$encoded")
                                    },
                                    onOpenSettings = { navController.navigate("settings") },
                                    pendingSharedFile = pendingSharedFile,
                                    onConsumeSharedFile = {
                                        pendingSharedFile = null
                                        // 清掉 Intent 上的 ACTION，防止 Activity 重建（如旋转）
                                        // 时重复触发分享跳转。
                                        intent.action = null
                                    },
                                )
                            }

                            // ---- 标签编辑页 ----
                            composable(
                                route = "editor/{path}",
                                arguments = listOf(navArgument("path") { type = NavType.StringType }),
                            ) { entry ->
                                val path = URLDecoder.decode(
                                    entry.arguments?.getString("path").orEmpty(), "UTF-8",
                                )
                                // 统一的"离开编辑页"逻辑：
                                // 若当前列表目录是分享缓存目录 → finish + 重启 Activity，
                                // 携带 restore_dir 恢复到上次启动目录；
                                // 否则正常 popBackStack。
                                val leaveEditor: () -> Unit = {
                                    if (musicViewModel.isInSharedIncomingDir()) {
                                        val restoreDir = musicViewModel.lastLaunchDirPath()
                                        val restart = Intent(
                                            this@MainActivity, MainActivity::class.java,
                                        ).apply {
                                            flags = Intent.FLAG_ACTIVITY_CLEAR_TOP or
                                                Intent.FLAG_ACTIVITY_NEW_TASK
                                            putExtra(EXTRA_RESTORE_DIR, restoreDir)
                                            // 关键：不携带原始 ACTION_SEND，避免二次触发分享逻辑
                                            action = null
                                        }
                                        startActivity(restart)
                                        finish()
                                        overridePendingTransition(0, 0)
                                    } else {
                                        navController.popBackStack()
                                    }
                                }
                                // 系统返回键也走同一段逻辑：防止 TagEditorScreen 内部
                                // 未拦截系统返回时绕过 onBack，直接 pop 落在 cache 目录。
                                BackHandler { leaveEditor() }
                                TagEditorScreen(
                                    viewModel = musicViewModel,
                                    path = path,
                                    onBack = leaveEditor,
                                    onOpenOnlineSearch = { keyword ->
                                        // 跳转独立联网搜索页（参考应用 SearchWebTagActivity）
                                        // 带上目标文件路径：点选结果时 ViewModel 直接对该文件
                                        // 启动"下载封面+歌词"流水线，不依赖编辑页转场时序。
                                        val kw = URLEncoder.encode(keyword, "UTF-8")
                                        val p = URLEncoder.encode(path, "UTF-8")
                                        navController.navigate("search/$kw/$p")
                                    },
                                )
                            }

                            // ---- 联网搜索页：整页 LazyColumn 承载几十条结果 ----
                            composable(
                                route = "search/{keyword}/{path}",
                                arguments = listOf(
                                    navArgument("keyword") { type = NavType.StringType },
                                    navArgument("path") { type = NavType.StringType },
                                ),
                            ) { entry ->
                                val keyword = URLDecoder.decode(
                                    entry.arguments?.getString("keyword").orEmpty(), "UTF-8",
                                )
                                val targetPath = URLDecoder.decode(
                                    entry.arguments?.getString("path").orEmpty(), "UTF-8",
                                )
                                OnlineSearchScreen(
                                    viewModel = musicViewModel,
                                    initialKeyword = keyword,
                                    targetPath = targetPath,
                                    onBack = { navController.popBackStack() },
                                )
                            }

                            // ---- 设置页（复刻参考应用 SettingsActivity 的可用条目） ----
                            composable("settings") {
                                SettingsScreen(onBack = { navController.popBackStack() })
                            }
                        }

                        // ============================================================
                        // 顶部 Snackbar：盖在所有页面之上，避开底部保存栏 / 编辑页
                        // 底部保存按钮与系统导航栏的遮挡。
                        // SnackbarHost 默认锚定底部，这里把它作为 Box 的顶层子项
                        // 用 align(TopCenter) 钉到屏幕顶部（状态栏之下）。
                        // ============================================================
                        SnackbarHost(
                            hostState = snackbarHostState,
                            modifier = Modifier
                                .align(Alignment.TopCenter)
                                .statusBarsPadding()
                                .padding(horizontal = 16.dp, vertical = 8.dp),
                        ) { data ->
                            Snackbar(
                                snackbarData = data,
                                shape = RoundedCornerShape(16.dp),
                                containerColor = MaterialTheme.colorScheme.inverseSurface,
                                contentColor = MaterialTheme.colorScheme.inverseOnSurface,
                                actionColor = MaterialTheme.colorScheme.inversePrimary,
                            )
                        }
                    }
                }
            }
        }
    }

    // ========================================================================
    // 分享入口（ACTION_SEND）：接收其它应用分享的音乐文件
    // 全部作为 MainActivity 的成员函数，避免顶层函数访问 private 成员的可见性问题。
    // ========================================================================

    /**
     * 支持的音乐扩展名（与 MusicRepository.listDirectory 的收录范围一致，
     * 16 种：mp3/flac/m4a/m4b/m4r/ogg/oga/opus/wav/wma/ape/dsf/dff/aif/aiff）。
     * 走 Intent 进来时 mimeType 可能是 audio/* 也可能是 */*，所以这里按扩展名兜底校验。
     */
    private val sharedMusicExts = setOf(
        "mp3", "flac", "m4a", "m4b", "m4r", "ogg", "oga", "opus",
        "wav", "wma", "ape", "dsf", "dff", "aif", "aiff",
    )

    /**
     * 从 Intent 提取分享文件的【绝对路径】；不是音乐文件 / 拿不到路径时返回 null。
     *
     * 三步：
     *   1. 只认 ACTION_SEND 的单条分享（EXTRA_STREAM），多选 SEND_MULTIPLE 暂不处理；
     *   2. content://（FileProvider / MediaStore URI）先 takePersistableUriPermission，
     *      再 copy 到应用缓存目录——因为「跳到该文件所在目录」需要一个真实磁盘路径，
     *      而 content URI 没有父目录概念；file:// 则直接取路径；
     *   3. 扩展名必须在支持列表里，否则视为"不支持的文件类型"静默跳过。
     */
    private fun extractSharedMusicPath(intent: Intent?): String? {
        if (intent?.action != Intent.ACTION_SEND) return null
        val uri = intent.getParcelableExtra<Uri>(Intent.EXTRA_STREAM) ?: return null
        val name = uri.lastPathSegment?.substringAfterLast('/')?.takeIf { it.isNotBlank() }
            ?: "shared_music"

        // 扩展名校验：content URI 的 lastPathSegment 可能是乱码（ContentProvider 内部名），
        // 此时若 mimeType 是 audio/* 就放行，否则跳过。
        val ext = name.substringAfterLast('.', "").lowercase()
        if (ext.isNotEmpty() && ext !in sharedMusicExts) {
            val mime = intent.type ?: ""
            if (!mime.startsWith("audio/")) return null
        } else if (ext.isEmpty()) {
            // 无扩展名（常见于 MediaStore 的数字 ID）：靠 mimeType 兜底
            val mime = intent.type ?: ""
            if (!mime.startsWith("audio/")) return null
        }

        return when {
            // file:// 协议：直接取绝对路径
            uri.scheme == "file" -> uri.path?.takeIf { it.isNotBlank() } ?: return null
            // content://：复制到应用缓存，拿到真实路径
            uri.scheme == "content" -> {
                // 持久化读权限：否则临时授权随本 Activity 生命周期结束就没了，
                // 后续"跳到目录 / 打开编辑页 / 读标签"都会失败。
                runCatching {
                    contentResolver.takePersistableUriPermission(
                        uri,
                        Intent.FLAG_GRANT_READ_URI_PERMISSION,
                    )
                }
                copySharedUriToCache(uri, name)
            }
            else -> null
        }
    }

    /**
     * 把 content:// URI 复制到应用缓存目录，返回本地绝对路径；失败返回 null。
     *
     * 注意：本函数由 handleSharedMusic 在 Dispatchers.IO 上调用（文件较大时
     * 不会阻塞 UI）。文件名保留原扩展名，便于后续 listDirectory / 编辑页识别。
     */
    private fun copySharedUriToCache(uri: Uri, name: String): String? = runCatching {
        val dir = File(cacheDir, "shared_incoming").apply { mkdirs() }
        // 同名文件加时间戳兜底，避免覆盖
        val stamp = System.currentTimeMillis()
        val base = name.substringBeforeLast('.', name)
        val target = File(dir, "${base}_$stamp.${name.substringAfterLast('.', "dat")}")
        contentResolver.openInputStream(uri)?.use { input ->
            target.outputStream().use { input.copyTo(it) }
        } ?: return null
        target.absolutePath
    }.getOrNull()

    /**
     * 分享入口主处理：
     *   - 落点目录在外部存储且没有「所有文件访问」权限 → 跳过（用户下次正常
     *     打开应用时仍会走权限引导，分享场景不打断流程）；
     *   - 文件不存在 / 父目录不是目录 → 跳过；
     *   - content:// 分享的文件会先被拷到 cacheDir/shared_incoming，
     *     handleSharedMusic 在 IO 线程完成拷贝后再切目录 / 写 pendingSharedFile。
     *
     * 线程：文件校验 + content URI 拷贝放到 Dispatchers.IO，避免主线程拷贝
     * 大文件造成 ANR；结果回主线程再写 pendingSharedFile / 通知 ViewModel。
     */
    private fun handleSharedMusic(path: String) {
        lifecycleScope.launch {
            val parent = withContext(Dispatchers.IO) {
                val file = File(path)
                val p = file.parentFile
                if (!file.isFile || p == null || !p.isDirectory) return@withContext null
                // 外部存储路径才需要 MANAGE_EXTERNAL_STORAGE；content:// 兜底复制到
                // 应用缓存（cacheDir/shared_incoming）的文件始终可读，不受此门槛限制。
                if (path.startsWith(Environment.getExternalStorageDirectory().absolutePath) &&
                    !Environment.isExternalStorageManager()
                ) {
                    return@withContext null
                }
                p
            } ?: return@launch

            // 切目录：acceptSharedFile 不写 prefs，避免把分享缓存目录记成"上次目录"
            musicViewModel.acceptSharedFile(parent)
            // 待打开文件：由 MusicListScreen 首帧后消费，打开编辑页
            pendingSharedFile = path
        }
    }
}