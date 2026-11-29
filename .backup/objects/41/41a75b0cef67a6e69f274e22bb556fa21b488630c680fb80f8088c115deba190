package myzxapp2.music_editor

import android.content.res.Configuration
import android.os.Bundle
import android.os.Environment
import androidx.activity.ComponentActivity
import androidx.activity.compose.BackHandler
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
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
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Snackbar
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.lifecycle.DefaultLifecycleObserver
import androidx.lifecycle.LifecycleOwner
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.navigation.NavType
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.rememberNavController
import androidx.navigation.navArgument
import myzxapp2.music_editor.ui.MusicViewModel
import myzxapp2.music_editor.ui.screens.MusicListScreen
import myzxapp2.music_editor.ui.screens.OnlineSearchScreen
import myzxapp2.music_editor.ui.screens.SettingsScreen
import myzxapp2.music_editor.ui.screens.TagEditorScreen
import myzxapp2.music_editor.ui.theme.MusicTagEditorTheme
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
 */
class MainActivity : ComponentActivity() {

    // ---- 参考应用 onConfigurationChanged 行为对齐 ----
    // Manifest 声明了 configChanges（orientation|keyboardHidden|screenSize|screenLayout），
    // 旋转时系统不会重建 Activity，而是回调本方法。
    /** 最近一次配置变更（默认中性配置；onCreate 前访问可得空配置对象而非 null）。 */
    private var newConfig: Configuration = Configuration()

    /** 上一次记录的屏幕方向，用于检测旋转。 */
    private var lastOrientation = Configuration.ORIENTATION_UNDEFINED

    override fun onConfigurationChanged(newConfig: Configuration) {
        super.onConfigurationChanged(newConfig)
        this.newConfig = newConfig
        if (this.newConfig.orientation != lastOrientation) {
            lastOrientation = this.newConfig.orientation
          
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        setContent {
            MusicTagEditorTheme {
                val navController = rememberNavController()
                // Activity 级共享 ViewModel：列表页与编辑页共用同一份数据
                val musicViewModel: MusicViewModel = viewModel()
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
                            // 已在存储根则不拦截，交回系统默认行为（退出应用）。
                            // 注意：isAtRoot() 不是快照状态，必须收集 currentDir
                            // 这个 StateFlow 才能让本作用域随目录变化重组、
                            // 重新计算 enabled（否则返回键拦截状态不会更新）。
                            val currentDir by musicViewModel.currentDir.collectAsStateWithLifecycle()
                            BackHandler(enabled = currentDir.absolutePath !=
                                Environment.getExternalStorageDirectory().absolutePath) {
                                musicViewModel.goUp()
                            }
                            MusicListScreen(
                                viewModel = musicViewModel,
                                onOpenFile = { path ->
                                    // 路径含 / 等字符，URL 编码后作为导航参数
                                    val encoded = URLEncoder.encode(path, "UTF-8")
                                    navController.navigate("editor/$encoded")
                                },
                                onOpenSettings = { navController.navigate("settings") },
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
                            TagEditorScreen(
                                viewModel = musicViewModel,
                                path = path,
                                onBack = { navController.popBackStack() },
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
}