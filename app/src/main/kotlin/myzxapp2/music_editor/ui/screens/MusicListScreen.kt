package myzxapp2.music_editor.ui.screens

import android.content.Context
import android.content.Intent
import android.net.Uri
import android.provider.Settings as AndroidSettings
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.animateContentSize
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.expandVertically
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.background
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.lazy.staggeredgrid.LazyVerticalStaggeredGrid
import androidx.compose.foundation.lazy.staggeredgrid.StaggeredGridCells
import androidx.compose.foundation.lazy.staggeredgrid.StaggeredGridItemSpan
import androidx.compose.foundation.lazy.staggeredgrid.itemsIndexed as itemsIndexedGrid
import androidx.compose.foundation.lazy.staggeredgrid.rememberLazyStaggeredGridState
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.Image
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.material3.OutlinedCard
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.KeyboardArrowRight
import androidx.compose.material.icons.rounded.ArrowUpward
import androidx.compose.material.icons.rounded.Delete
import androidx.compose.material.icons.rounded.DriveFileRenameOutline
import androidx.compose.material.icons.rounded.Folder
import androidx.compose.material.icons.rounded.FolderOpen
import androidx.compose.material.icons.rounded.LibraryMusic
import androidx.compose.material.icons.rounded.MusicNote
import androidx.compose.material.icons.rounded.MoreVert
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material.icons.rounded.SearchOff
import androidx.compose.material.icons.rounded.Settings
import androidx.compose.material.icons.rounded.Share
import androidx.compose.material.icons.rounded.Subtitles
import androidx.compose.material.icons.rounded.Title
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.IconButtonDefaults
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearWavyProgressIndicator
import androidx.compose.material3.ListItem
import androidx.compose.material3.ListItemDefaults
import androidx.compose.material3.LoadingIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.ripple
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.blur
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.res.stringResource
import myzxapp2.music_editor.R
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.zIndex
import androidx.core.content.FileProvider
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.delay
import myzxapp2.music_editor.data.AppSettingsStore
import myzxapp2.music_editor.data.DirEntry
import myzxapp2.music_editor.data.ScrimMode
import myzxapp2.music_editor.ui.MusicViewModel
import myzxapp2.music_editor.ui.components.ArtworkImage
import myzxapp2.music_editor.ui.components.FastScroller
import myzxapp2.music_editor.ui.components.formatDuration
import myzxapp2.music_editor.ui.components.sectionLabelOf
import java.io.File

/**
 * 目录浏览页 —— 参考应用「音乐标签」的主界面（文件管理器式）。
 *
 * ## 整体结构
 *
 * Scaffold
 * ├── topBar  半透明顶栏（返回 / 标题 / 搜索 / 菜单 + 可折叠搜索框 + 1px 分割线）
 * └── content
 *     ├── 主体内容（按 UiState 分发：权限引导 / 列表 / 空态）
 *     ├── 遮罩层（TRANSLUCENT 方案的半透明纱幕）
 *     └── 加载面板（LoadingIndicator + 波浪进度条）
 *
 * 另有若干覆层状态：底部动作条（长按条目）、重命名 / 删除确认对话框。
 *
 * ## 设计要点
 *
 * 1. 顶栏为固定静态结构，不做滚动折叠式 TopAppBar：一行
 *    「↑ 返回上一层 + 标题 + 搜索 + 菜单」，下方 1px 分割线。
 * 2. 搜索框收进顶栏，点搜索图标展开；列表一滑动就自动收起并清焦点/键盘。
 * 3. 重新加载 / 搜索 / 设置 收进右侧菜单，顶栏只留一个入口。
 * 4. 列表项零动画：滚动/过滤/增删全部瞬时布局，避免掉帧。
 * 5. 读取标签时按设置叠遮罩（外观 → 加载遮罩）：
 *    - TRANSLUCENT：半透明纱幕，纯色 Box，GPU 开销≈0（默认）；
 *    - BLUR：Modifier.blur(18.dp)（API 31+ 内部即系统
 *      RenderEffect.createBlurEffect 的离屏模糊），且只在加载期间挂载，
 *      加载结束立刻撤掉，滑动期零额外开销；
 *    - NONE：不遮罩，只留中间加载面板。
 *    加载面板叠 LoadingIndicator（视觉）+ LinearWavyProgressIndicator（真实进度）。
 * 6. 长按音乐文件弹底部动作条：重命名 / 按标签重命名（歌名-年份）/ 输出 LRC /
 *    分享 / 删除。
 * 7. 音乐行右侧用扩展名徽标（MP3 / FLAC…）替代原来的警告感叹号。
 * 8. 封面缩略图：有内嵌封面直接用，没有则用动态取色的深色占位块。
 *
 * ## 布局细节
 *
 * - 顶栏背景用 surfaceContainer.copy(alpha = 0.82f)，配合 onSizeChanged
 *   实测高度作为列表的顶部 contentPadding，列表可滚到半透明顶栏底下、隔纱透出。
 * - 副标题（目录统计）不限行数：文本多长就显示多少行，不再截断；
 *   顶栏高度随副标题行数自适应，列表顶部留白同步变化。
 *
 * @param viewModel 全局共享的 MusicViewModel（目录 / 标签 / 分页状态中枢）
 * @param listState 列表滚动状态。必须由调用方（导航作用域之外）持有并传入：
 *                  放进本函数 remember 的话，去编辑页时组合被销毁，位置就丢了。
 *                  LazyListState 自身记录 firstVisibleItemIndex/offset，
 *                  重新 attach 会自动回到原位置，无需额外恢复逻辑。
 * @param onOpenFile 点击音频文件回调（携带绝对路径，导航到编辑页）
 * @param onOpenSettings 打开设置页
 * @param pendingSharedFile 分享入口：onCreate/onNewIntent 提取到待打开文件时传入（非空即消费一次）
 * @param onConsumeSharedFile 分享文件消费完毕回调
 */
@OptIn(ExperimentalMaterial3Api::class, ExperimentalMaterial3ExpressiveApi::class)
@Composable
fun MusicListScreen(
    viewModel: MusicViewModel,
    listState: LazyListState = rememberLazyListState(),
    onOpenFile: (String) -> Unit,
    onOpenSettings: () -> Unit,
    pendingSharedFile: String? = null,
    onConsumeSharedFile: () -> Unit = {},
) {
    val context = LocalContext.current
    val density = LocalDensity.current
    val focusManager = LocalFocusManager.current

    // ---- 状态订阅 ----
    val uiState by viewModel.uiState.collectAsStateWithLifecycle()
    val entries by viewModel.visibleEntries.collectAsStateWithLifecycle()
    val query by viewModel.query.collectAsStateWithLifecycle()
    val currentDir by viewModel.currentDir.collectAsStateWithLifecycle()
    // 分页加载（设置「一次性加载全部」= 关）：底部提示 + 防重入标志
    val hasMore by viewModel.hasMoreMusic.collectAsStateWithLifecycle()
    val loadingMore by viewModel.loadingMore.collectAsStateWithLifecycle()
    val pagedStat by viewModel.pagedStat.collectAsStateWithLifecycle()

    // ------------------------------------------------------------------
    // 切目录的整屏弹簧动效
    //
    // 为什么不用 AnimatedContent：转场期间会同时存在两个列表槽位，而两处
    // 都要挂同一个 LazyListState（一个 state 不能同时绑两个 LazyLayout）。
    // 所以改成给内容容器挂 graphicsLayer，用 Animatable 弹一次，
    // 列表实例始终只有一个。
    //
    // 本 effect 每次进入组合都会跑（从编辑页/设置页返回也算）。只有 dirKey
    // 真的变了才回顶部；否则会把「返回原目录」误判成「换目录」，
    // 列表被强行拽回顶部。lastDirKey 初值即当前 dirKey，
    // 首次组合天然落入「不相等？否」分支，不跳转。
    // ------------------------------------------------------------------
    val dirKey = currentDir.absolutePath
    var lastDirKey by remember { mutableStateOf(dirKey) }
    /** 1 = 进入更深层（内容自下而上弹入）；-1 = 返回上一层（自上而下）。 */
    var dirSpringSign by remember { mutableIntStateOf(1) }
    val dirSpring = remember { Animatable(0f) }

    LaunchedEffect(dirKey) {
        if (dirKey == lastDirKey) return@LaunchedEffect
        // 方向判定：新路径是旧路径的前缀（且更短）= 在往上走
        dirSpringSign = if (dirKey.length < lastDirKey.length &&
            lastDirKey.startsWith(dirKey)
        ) -1 else 1
        lastDirKey = dirKey
        // 换目录一律回到顶部（否则上层目录会停在上次浏览的下标处）
        listState.scrollToItem(0)
        // 从 1（起始位移）弹回 0；spring 参数偏「有轻微回弹」的表现力手感
        dirSpring.snapTo(1f)
        dirSpring.animateTo(
            0f,
            spring(dampingRatio = 0.62f, stiffness = Spring.StiffnessMediumLow),
        )
    }

    // 顶栏搜索框是否展开
    var searchOpen by remember { mutableStateOf(false) }

    // 长按动作条相关状态
    var actionTarget by remember { mutableStateOf<DirEntry?>(null) }
    var renameTarget by remember { mutableStateOf<DirEntry?>(null) }
    var deleteTarget by remember { mutableStateOf<DirEntry?>(null) }
    val sheetState = rememberModalBottomSheetState()

    val isRoot = viewModel.isAtRoot()
    val rootLabel = stringResource(R.string.root_dir)
    val openingDir = stringResource(R.string.opening_dir)
    val permTitle = stringResource(R.string.perm_title)
    val dirTitle = if (isRoot) rootLabel else currentDir.name

    val loading = uiState is MusicViewModel.UiState.Loading
    // ------------------------------------------------------------------
    // 整屏进度面板的可见条件：首批解析（Loading）与「滑到底部的分页续载」
    // 一律照常显示 —— 只要还在解析就有反馈。
    //
    // 之前那个「面板一直挂着」的 bug 不是显示问题，而是 loadMoreMusic
    // 起的是独立协程，切目录时取消不掉，_loadingMore 被孤儿协程打成 true
    // 后再没人置回。根因已在 MusicViewModel（dirGen + finally）修掉：
    // 解析结束 / 作废 / 异常都保证 loadingMore 归位。
    // ------------------------------------------------------------------
    val showPanel = loading || loadingMore
    // 遮罩方案由设置决定（外观 → 加载遮罩）：
    //   TRANSLUCENT = 半透明纱幕（默认，纯色 Box，开销≈0）
    //   BLUR        = Modifier.blur(18.dp)（API 31+ 内部即系统 RenderEffect
    //                 离屏高斯模糊；只在加载期间挂载，加载结束立刻撤掉，
    //                 不影响滑动）
    //   NONE        = 不遮罩，只留中间加载面板
    val scrimMode = AppSettingsStore.loadingScrimMode

    // 设置里改了「加载内嵌封面」后要重扫当前目录才看得出效果
    // （开→补出缩略图，关→立刻清掉）。首次组合不触发，同 showHiddenFiles。
    var artworkSettingInitialized by remember { mutableStateOf(false) }
    LaunchedEffect(AppSettingsStore.loadArtwork) {
        if (!artworkSettingInitialized) {
            artworkSettingInitialized = true
        } else {
            viewModel.refresh()
        }
    }

    // 设置里改了「显示隐藏文件」后需要重新列目录才能生效。
    // 首次组合不触发（避免启动时重复加载一次目录），只响应真正的设置变化。
    var hiddenSettingInitialized by remember { mutableStateOf(false) }
    LaunchedEffect(AppSettingsStore.showHiddenFiles) {
        if (!hiddenSettingInitialized) {
            hiddenSettingInitialized = true
        } else {
            viewModel.refresh()
        }
    }

    // 改了「一次性加载全部音乐文件」同样要重扫才生效
    // （开→一次读全部；关→回到首批 100 条 + 滑到底续读）。
    var loadAllSettingInitialized by remember { mutableStateOf(false) }
    LaunchedEffect(AppSettingsStore.loadAllAtOnce) {
        if (!loadAllSettingInitialized) {
            loadAllSettingInitialized = true
        } else {
            viewModel.refresh()
        }
    }

    // ------------------------------------------------------------------
    // 分享入口：收到待打开文件 → 跳到编辑页，然后清掉 pending。
    //
    // 为什么要等 uiState 就绪：分享落地时 acceptSharedFile 刚把目录换成
    // 文件所在目录、首批还在解析。直接跳编辑页的话，编辑页读到的是旧列表
    // ——文件可能还没进 _entries，findByPath 落空走磁盘兜底，虽然功能没错，
    // 但多一次 IO；等 Ready 再跳，编辑页直接命中内存列表。
    //
    // 为什么用 LaunchedEffect(pendingSharedFile)：空 → 非空时自动触发，
    // 与目录加载完成的时序自然对齐；消费后回调置空，本 effect 不再重入。
    // ------------------------------------------------------------------
    LaunchedEffect(pendingSharedFile) {
        val path = pendingSharedFile ?: return@LaunchedEffect
        // 等目录加载完成（Ready）再跳；NeedPermission（分享路径被权限门槛
        // 拦下）时 pendingSharedFile 不会写入，也不会走到这里。
        while (uiState is MusicViewModel.UiState.Loading) {
            delay(50)
        }
        onOpenFile(path)
        onConsumeSharedFile()
    }

    // 列表一开始滑动就收起搜索框（并清焦点/键盘）
    LaunchedEffect(listState) {
        snapshotFlow { listState.isScrollInProgress }.collect { scrolling ->
            if (scrolling && searchOpen) {
                searchOpen = false
                focusManager.clearFocus()
            }
        }
    }
    // 1px 分割线：把物理 1px 换算成 dp（Compose 里厚度单位是 Dp）
    val hairline = with(density) { 1.toDp() }

    // 顶栏实测高度（px，含状态栏与展开的搜索框）——用于让列表滚到顶栏之下
    var topBarHeightPx by remember { mutableIntStateOf(0) }
    val topBarHeight = with(density) { topBarHeightPx.toDp() }

    Scaffold(
        modifier = Modifier.fillMaxSize(),
        // 顶栏自己处理状态栏 insets，避免 Scaffold 重复补一次
        contentWindowInsets = WindowInsets(0, 0, 0, 0),
        topBar = {
            // ------------------------------------------------------------
            // 静态顶栏：返回(↑) + 标题 + 搜索 + 菜单，下方 1px 分割线
            //
            // 半透明：背景用 surfaceContainer.copy(alpha = 0.82f)，同时用
            // onSizeChanged 量出顶栏总高（含状态栏 + 展开的搜索框），
            // 再作为列表的顶部 contentPadding —— 于是列表能滚到顶栏底下、
            // 隔着纱幕透出来。onSizeChanged 必须排在 padding 之前（外侧），
            // 量到的才是包含 insets 的完整高度。
            // ------------------------------------------------------------
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    // 内容区已铺满整屏（列表会滚到顶栏底下），用 zIndex 保证
                    // 半透明顶栏始终画在列表之上，不被内容盖住。
                    .zIndex(1f)
                    .onSizeChanged { topBarHeightPx = it.height }
                    .background(
                        if (AppSettingsStore.translucentTopBar)
                            MaterialTheme.colorScheme.surfaceContainer.copy(alpha = 0.82f)
                        else
                            MaterialTheme.colorScheme.surfaceContainer
                    )
                    .statusBarsPadding(),
            ) {
                // 内层 Column 只管内容留白；分割线放外层不吃左右 padding，
                // 满格通宽。
                Column(Modifier.padding(start = 16.dp, top = 16.dp, end = 16.dp)) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 4.dp, vertical = 4.dp),
                ) {
                    // 「↑」回到上一层目录（存储根目录隐藏，因为没有更上层）
                    if (!isRoot) {
                        IconButton(
                            onClick = { viewModel.goUp() },
                            shapes = IconButtonDefaults.shapes(),
                        ) {
                            Icon(
                                Icons.Rounded.ArrowUpward,
                                contentDescription = stringResource(R.string.cd_parent_dir),
                            )
                        }
                    } else {
                        // 根目录保留同宽占位，保证标题左对齐不跳动
                        Spacer(Modifier.width(12.dp))
                    }

                    // 标题 + 副标题（目录名 / 条目统计）
                    Column(Modifier.weight(1f)) {
                        Text(
                            dirTitle,
                            style = MaterialTheme.typography.titleLargeEmphasized,
                            fontWeight = FontWeight.Bold,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                        val stat = when (val s = uiState) {
                            is MusicViewModel.UiState.Loading ->
                                if (s.total == 0) openingDir
                                else stringResource(R.string.reading_tags, s.done, s.total)
                            MusicViewModel.UiState.Ready -> {
                                val dirs = entries.count { it.isDirectory }
                                val songs = entries.count { !it.isDirectory }
                                val base = stringResource(R.string.dir_stat, dirs, songs)
                                // 先存局部变量：pagedStat 是委托属性，智能转换取不到
                                val stat = pagedStat
                                // 续载进行中：副标题直接报「读取标签 x/y」（与整屏面板同源）
                                if (loadingMore && stat != null)
                                    stringResource(R.string.reading_tags, stat.first, stat.second)
                                else {
                                    // 分页模式下额外显示「已加载 x / 共 y」
                                    val paged = if (stat != null && stat.second > songs)
                                        stringResource(R.string.dir_stat_paged, stat.first, stat.second)
                                    else ""
                                    base + paged
                                }
                            }
                            MusicViewModel.UiState.NeedPermission -> permTitle
                        }
                        // 副标题：不限行数，文本多长就显示多少行（不加 maxLines/overflow）
                        Text(
                            stat,
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }

                    // 搜索：展开/收起顶栏内的输入框
                    IconButton(
                        onClick = {
                            searchOpen = !searchOpen
                            if (!searchOpen) {
                                viewModel.query.value = ""
                                focusManager.clearFocus()
                            }
                        },
                        shapes = IconButtonDefaults.shapes(),
                    ) {
                        Icon(
                            Icons.Rounded.Search,
                            contentDescription = stringResource(R.string.cd_search_this_dir),
                        )
                    }

                    MenuButton(
                        onReload = { viewModel.refresh() },
                        onSettings = onOpenSettings,
                    )
                }

                // ---- 可折叠搜索框（点击搜索图标时展开，滑动时自动收起） ----
                AnimatedVisibility(
                    visible = searchOpen,
                    enter = expandVertically(tween(180)) + fadeIn(tween(180)),
                    exit = shrinkVertically(tween(180)) + fadeOut(tween(180)),
                ) {
                    OutlinedTextField(
                        value = query,
                        onValueChange = { viewModel.query.value = it },
                        placeholder = { Text(stringResource(R.string.search_dir_placeholder)) },
                        leadingIcon = { Icon(Icons.Rounded.Search, null) },
                        singleLine = true,
                        shape = RoundedCornerShape(20.dp),
                        keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
                        keyboardActions = KeyboardActions(
                            onSearch = { focusManager.clearFocus() },
                        ),
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 12.dp)
                            .padding(bottom = 8.dp),
                    )
                }
                }
                // divider outside padding -> full width;
                Spacer(Modifier.height(4.dp))
                HorizontalDivider(
                    thickness = hairline,
                    color = MaterialTheme.colorScheme.outlineVariant,
                )
            }
        },
    ) { _ ->
        // 半透明顶栏：这里刻意不吃 Scaffold 给的顶部 padding，让内容区从屏幕
        // 顶部铺起、能滚到顶栏底下；顶栏高度改为加进 DirList 的 contentPadding，
        // 因此初始静止时条目仍在顶栏下方，只有滚动时才穿过半透明层。
        Box(
            modifier = Modifier
                .fillMaxSize(),
        ) {
            // ============================================================
            // 主体内容：加载期间的表现由设置里的「加载遮罩」决定。
            // BLUR 方案下给整块内容挂 Modifier.blur(18.dp)（API 31+ 内部即
            // 系统 RenderEffect 离屏模糊）。加载结束 showPanel=false →
            // 修饰符不挂 → 滑动期永远零额外开销。
            // ============================================================
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    // ---- 整屏弹簧转场 ----
                    // dirSpring: 1 → 0 弹回。sign 决定位移方向：
                    //   进下层(+1) = 内容从下方浮起；返回上层(-1) = 从上方落回。
                    // 叠加轻微缩放与淡入，形成纵深（Material 分层推进的手感）。
                    // 用 graphicsLayer 而非 AnimatedContent：列表实例必须唯一。
                    .graphicsLayer {
                        val p = dirSpring.value
                        if (p != 0f) {
                            alpha = 1f - p * 0.45f
                            translationY = p * dirSpringSign * size.height * 0.16f
                            scaleX = 1f - p * 0.05f
                            scaleY = 1f - p * 0.05f
                        }
                    }
                    .then(
                        // BLUR 方案：加载期间给整块内容挂离屏模糊
                        if (showPanel && scrimMode == ScrimMode.BLUR) Modifier.blur(18.dp)
                        else Modifier,
                    ),
            ) {
                when (uiState) {
                    MusicViewModel.UiState.NeedPermission -> PermissionCard(
                        onGrant = {
                            context.startActivity(
                                Intent(
                                    AndroidSettings.ACTION_MANAGE_APP_ALL_FILES_ACCESS_PERMISSION,
                                    Uri.parse("package:${context.packageName}"),
                                )
                            )
                        },
                    )

                    is MusicViewModel.UiState.Loading -> {
                        if (entries.isEmpty()) {
                            // 还没有任何条目可显示：只留空白（上面叠着加载面板）
                            Spacer(Modifier.fillMaxSize())
                        } else {
                            DirList(
                                entries = entries,
                                listState = listState,
                                onOpenDir = { viewModel.openDirectory(it) },
                                onOpenFile = onOpenFile,
                                onLongPress = { actionTarget = it },
                                topPadding = topBarHeight,
                                hasMore = hasMore,
                                loadingMore = loadingMore,
                                onLoadMore = { viewModel.loadMoreMusic() },
                            )
                        }
                    }

                    MusicViewModel.UiState.Ready -> {
                        if (entries.isEmpty()) EmptyState(hasQuery = query.isNotBlank())
                        else DirList(
                            entries = entries,
                            listState = listState,
                            onOpenDir = { viewModel.openDirectory(it) },
                            onOpenFile = onOpenFile,
                            onLongPress = { actionTarget = it },
                            topPadding = topBarHeight,
                            hasMore = hasMore,
                            loadingMore = loadingMore,
                            onLoadMore = { viewModel.loadMoreMusic() },
                        )
                    }
                }
            }

            // ---- 加载遮罩（仅 TRANSLUCENT 方案）：纯色半透明 Box，淡入淡出，GPU 开销≈0 ----
            AnimatedVisibility(
                visible = showPanel && scrimMode == ScrimMode.TRANSLUCENT,
                enter = fadeIn(tween(200)),
                exit = fadeOut(tween(260)),
            ) {
                Box(
                    Modifier
                        .fillMaxSize()
                        .background(
                            MaterialTheme.colorScheme.surface.copy(alpha = 0.55f)
                        )
                )
            }

            // ============================================================
            // 读取标签时的加载面板（浮在纱幕之上）
            //   LoadingIndicator -> 纯视觉表现力动效
            //   WavyProgress    -> 真实进度（done / total）
            // ============================================================
            AnimatedVisibility(
                visible = showPanel,
                enter = fadeIn(tween(200)),
                exit = fadeOut(tween(200)),
                modifier = Modifier.align(Alignment.Center),
            ) {
                // 进度数值有两个来源：
                //   首批解析 → uiState.Loading(done, total)
                //   滑到底部续载 → pagedStat（此时 uiState 已是 Ready，
                //     parseUpTo 每批实时把「已解析/总数」写进去）
                // 拿不到确定值时退回不确定进度（只转圈，不画百分比）。
                val panelProg: Pair<Int, Int>? = when (val st = uiState) {
                    is MusicViewModel.UiState.Loading ->
                        if (st.total > 0) st.done to st.total else null
                    else -> pagedStat?.takeIf { it.second > 0 }
                }
                Surface(
                    shape = RoundedCornerShape(28.dp),
                    color = MaterialTheme.colorScheme.surfaceContainerHigh,
                    tonalElevation = 6.dp,
                    shadowElevation = 8.dp,
                ) {
                    Column(
                        horizontalAlignment = Alignment.CenterHorizontally,
                        modifier = Modifier.padding(horizontal = 28.dp, vertical = 24.dp),
                    ) {
                        // 视觉层：MD3E 表现力加载器
                        LoadingIndicator(modifier = Modifier.size(56.dp))
                        Spacer(Modifier.height(16.dp))
                        Text(
                            text = panelProg?.let {
                                stringResource(R.string.reading_tags_panel, it.first, it.second)
                            } ?: openingDir,
                            style = MaterialTheme.typography.titleSmallEmphasized,
                        )
                        Spacer(Modifier.height(4.dp))
                        Text(
                            text = stringResource(R.string.reading_partial_hint),
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                        Spacer(Modifier.height(14.dp))
                        // 真实进度层：波浪进度条（确定性 / 不确定两种形态）
                        if (panelProg != null) {
                            LinearWavyProgressIndicator(
                                progress = {
                                    panelProg.first.toFloat() / panelProg.second
                                        .coerceAtLeast(1)
                                },
                                modifier = Modifier
                                    .width(180.dp)
                                    .height(8.dp),
                            )
                        } else {
                            LinearWavyProgressIndicator(
                                modifier = Modifier
                                    .width(180.dp)
                                    .height(8.dp),
                            )
                        }
                    }
                }
            }
        }
    }

    // ----------------------------------------------------------------
    // 长按动作条：重命名 / 按标签重命名 / 输出 LRC / 分享 / 删除
    // ----------------------------------------------------------------
    actionTarget?.let { target ->
        // chooser 标题先在 Composable 作用域取好：onClick 是普通 lambda，
        // 里面不能再调 stringResource。
        val shareTitle = stringResource(R.string.share_chooser, target.file.name)
        val lrcShareTitle = stringResource(R.string.share_chooser_lrc)
        ModalBottomSheet(
            onDismissRequest = { actionTarget = null },
            sheetState = sheetState,
        ) {
            Column(Modifier.padding(bottom = 12.dp)) {
                Text(
                    target.music?.displayTitle ?: target.file.name,
                    style = MaterialTheme.typography.titleMediumEmphasized,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.padding(horizontal = 24.dp, vertical = 8.dp),
                )
                // 重命名（仅音频文件；文件夹不支持，避免误操作整目录）
                if (!target.isDirectory) {
                    SheetAction(
                        icon = { Icon(Icons.Rounded.DriveFileRenameOutline, null) },
                        title = stringResource(R.string.action_rename_file),
                    ) {
                        renameTarget = target
                        actionTarget = null
                    }
                    // 按标签规律重命名：标题改为「歌名-年份」并同步写回标签 + 文件名
                    SheetAction(
                        icon = { Icon(Icons.Rounded.Title, null) },
                        title = stringResource(R.string.action_rename_by_tag),
                    ) {
                        viewModel.renameByTag(target.file.absolutePath)
                        actionTarget = null
                    }
                    // 导出歌词为同目录 .lrc，随后拉起分享
                    SheetAction(
                        icon = { Icon(Icons.Rounded.Subtitles, null) },
                        title = stringResource(R.string.action_export_lrc),
                    ) {
                        // chooser 标题已在上面组合期取好（onClick 里调不了 stringResource）
                        viewModel.exportLrc(target.file.absolutePath) { lrc ->
                            shareFile(context, lrc, lrcShareTitle, mime = "text/plain")
                        }
                        actionTarget = null
                    }
                }
                // 分享
                SheetAction(
                    icon = { Icon(Icons.Rounded.Share, null) },
                    title = stringResource(R.string.action_share_file),
                ) {
                    shareFile(context, target.file, shareTitle)
                    actionTarget = null
                }
                // 删除（红色）
                SheetAction(
                    icon = {
                        Icon(
                            Icons.Rounded.Delete, null,
                            tint = MaterialTheme.colorScheme.error,
                        )
                    },
                    title = stringResource(R.string.action_delete_file),
                    textColor = MaterialTheme.colorScheme.error,
                ) {
                    deleteTarget = target
                    actionTarget = null
                }
            }
        }
    }

    // ----------------------------------------------------------------
    // 重命名对话框
    // ----------------------------------------------------------------
    renameTarget?.let { target ->
        var text by remember(target.file.absolutePath) { mutableStateOf(target.file.name) }
        AlertDialog(
            onDismissRequest = { renameTarget = null },
            title = { Text(stringResource(R.string.action_rename_file)) },
            text = {
                OutlinedTextField(
                    value = text,
                    onValueChange = { text = it },
                    singleLine = true,
                    label = { Text(stringResource(R.string.rename_field_label)) },
                )
            },
            confirmButton = {
                TextButton(
                    onClick = {
                        val newName = text.trim()
                        renameTarget = null
                        if (newName.isNotBlank() && newName != target.file.name) {
                            viewModel.renameFile(target.file.absolutePath, newName)
                        }
                    },
                    shapes = ButtonDefaults.shapes(),
                ) { Text(stringResource(R.string.ok)) }
            },
            dismissButton = {
                TextButton(
                    onClick = { renameTarget = null },
                    shapes = ButtonDefaults.shapes(),
                ) {
                    Text(stringResource(R.string.cancel))
                }
            },
        )
    }

    // ----------------------------------------------------------------
    // 删除确认对话框（不可撤销，必须二次确认）
    // ----------------------------------------------------------------
    deleteTarget?.let { target ->
        AlertDialog(
            onDismissRequest = { deleteTarget = null },
            title = { Text(stringResource(R.string.action_delete_file)) },
            text = {
                Text(
                    // 文件名里的 % 不需要转义：它是 format 的实参，不会被再次解析
                    stringResource(R.string.delete_confirm, target.file.name),
                )
            },
            confirmButton = {
                TextButton(
                    onClick = {
                        viewModel.deleteFile(target.file.absolutePath)
                        deleteTarget = null
                    },
                    shapes = ButtonDefaults.shapes(),
                ) {
                    Text(
                        stringResource(R.string.delete),
                        color = MaterialTheme.colorScheme.error,
                    )
                }
            },
            dismissButton = {
                TextButton(
                    onClick = { deleteTarget = null },
                    shapes = ButtonDefaults.shapes(),
                ) {
                    Text(stringResource(R.string.cancel))
                }
            },
        )
    }
}

/**
 * 顶栏右侧的「菜单」按钮。
 * 重新加载与设置都收进这里，顶栏只留一个入口，视觉更干净
 * （符合参考应用的 Toolbar 结构）。
 */
@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
private fun MenuButton(
    onReload: () -> Unit,
    onSettings: () -> Unit,
) {
    var expanded by remember { mutableStateOf(false) }
    Box {
        IconButton(
            onClick = { expanded = true },
            shapes = IconButtonDefaults.shapes(),
        ) {
            Icon(Icons.Rounded.MoreVert, contentDescription = stringResource(R.string.menu))
        }
        DropdownMenu(expanded = expanded, onDismissRequest = { expanded = false }) {
            DropdownMenuItem(
                text = { Text(stringResource(R.string.menu_reload)) },
                leadingIcon = { Icon(Icons.Rounded.Refresh, null) },
                onClick = {
                    expanded = false
                    onReload()
                },
            )
            DropdownMenuItem(
                text = { Text(stringResource(R.string.menu_settings)) },
                leadingIcon = { Icon(Icons.Rounded.Settings, null) },
                onClick = {
                    expanded = false
                    onSettings()
                },
            )
        }
    }
}

/** 底部动作条里的一行（图标 + 标题）。 */
@Composable
private fun SheetAction(
    icon: @Composable () -> Unit,
    title: String,
    textColor: Color = MaterialTheme.colorScheme.onSurface,
    onClick: () -> Unit,
) {
    ListItem(
        headlineContent = {
            Text(title, style = MaterialTheme.typography.titleMedium, color = textColor)
        },
        leadingContent = icon,
        colors = ListItemDefaults.colors(containerColor = Color.Transparent),
        modifier = Modifier
            .fillMaxWidth()
            .combinedClickable(onClick = onClick),
    )
}

/**
 * 目录条目列表：文件夹行 + 音频行混排（仓库层已保证文件夹在前）。
 *
 * 性能说明：列表项的所有动画都已彻底删除 —— 既没有逐项 Animatable 弹簧
 * 入场，也没有 animateItem() 的位移/淡变。滚动、过滤、增删时列表都只做
 * 瞬时布局，零动画开销，滑动最顺。
 */
@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
private fun DirList(
    entries: List<DirEntry>,
    listState: LazyListState,
    onOpenDir: (File) -> Unit,
    onOpenFile: (String) -> Unit,
    onLongPress: (DirEntry) -> Unit,
    /** 顶栏实测高度：作为列表顶部留白，静止时条目不钻到半透明顶栏下。 */
    topPadding: Dp = 0.dp,
    /** 分页模式：是否还有未加载的下一批。 */
    hasMore: Boolean = false,
    /** 分页模式：下一批正在解析。 */
    loadingMore: Boolean = false,
    /** 滑到最底部时回调（触发加载下一批）。 */
    onLoadMore: () -> Unit = {},
) {
    // 专辑模式：改用 LazyVerticalStaggeredGrid 瀑布流（独立 grid 状态，
    // 不占用普通列表的 listState，也不挂 FastScroller）。
    if (AppSettingsStore.albumMode) {
        AlbumGrid(
            entries = entries,
            onOpenDir = onOpenDir,
            onOpenFile = onOpenFile,
            onLongPress = onLongPress,
            topPadding = topPadding,
            hasMore = hasMore,
            loadingMore = loadingMore,
            onLoadMore = onLoadMore,
        )
        return
    }

    // ---- 触底检测：最后一条已可见就请求下一批 ----
    // 只依赖 hasMore / loadingMore 变化时重建，避免每次滚动都重算。
    LaunchedEffect(listState, hasMore, loadingMore) {
        snapshotFlow {
            val info = listState.layoutInfo
            val lastVisible = info.visibleItemsInfo.lastOrNull()?.index ?: -1
            // 减 1 是给底部的「加载更多」占位行留位置
            val reachedBottom = lastVisible >= info.totalItemsCount - 2
            Triple(lastVisible, info.totalItemsCount, reachedBottom)
        }.distinctUntilChanged()
            .collect { (_, _, atBottom) ->
                if (atBottom && hasMore && !loadingMore) onLoadMore()
            }
    }

    // 外层 Box：LazyColumn + 右侧快速滚动条叠在一起
    Box(Modifier.fillMaxSize()) {
        LazyColumn(
            state = listState,
            contentPadding = PaddingValues(
                start = 16.dp, end = 16.dp,
                top = topPadding + 8.dp, bottom = 8.dp,
            ),
            verticalArrangement = Arrangement.spacedBy(8.dp),
            modifier = Modifier.fillMaxSize(),
        ) {
            itemsIndexed(entries, key = { _, e -> e.file.absolutePath }) { _, entry ->
                // 纯静态修饰符：不加 animateItem()、不加任何入场/位移动画
                val itemModifier = Modifier.fillMaxWidth()
                if (entry.isDirectory) {
                    FolderRow(
                        dir = entry.file,
                        onClick = { onOpenDir(entry.file) },
                        onLongClick = { onLongPress(entry) },
                        modifier = itemModifier,
                    )
                } else {
                    MusicRow(
                        entry = entry,
                        onClick = { onOpenFile(entry.file.absolutePath) },
                        onLongClick = { onLongPress(entry) },
                        modifier = itemModifier,
                    )
                }
            }

            // ---- 分页模式的底部行：加载下一批时转圈，否则提示「上滑继续加载」 ----
            if (hasMore || loadingMore) {
                item(key = "load_more_footer") {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.Center,
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(vertical = 14.dp),
                    ) {
                        if (loadingMore) {
                            LoadingIndicator(modifier = Modifier.size(20.dp))
                            Spacer(Modifier.width(10.dp))
                        }
                        Text(
                            if (loadingMore) stringResource(R.string.loading_more)
                            else stringResource(R.string.load_more_hint),
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                }
            }
        }

        // ---- 快速滚动条（对齐参考应用 FastScrollRecyclerView）----
        // 气泡标签用条目名首字（文件夹名 / 歌名），中文取首字、英文取首字母大写。
        // 顶部让开半透明顶栏的高度：轨道不被顶栏纱幕盖住，比例换算也更准。
        FastScroller(
            listState = listState,
            itemCount = entries.size,
            labelProvider = { i ->
                entries.getOrNull(i)?.let { e ->
                    sectionLabelOf(
                        e.music?.displayTitle ?: e.file.name
                    )
                } ?: ""
            },
            modifier = Modifier
                .align(Alignment.CenterEnd)
                .padding(top = topPadding),
        )
    }
}

/**
 * 专辑模式 —— LazyVerticalStaggeredGrid 瀑布流（对应 View 的 StaggeredGridLayoutManager）。
 *
 * - 列数取 AppSettingsStore.albumColumns（默认 2，在设置页用滑动条调整 2..4，已持久化）；
 * - 卡片间距 10.dp（横 + 纵向 spacedBy）。
 *
 * 注：与普通列表不同，这里用独立的 grid 状态（不复用外部 LazyListState，
 * 也不挂 FastScroller）。
 */
@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
private fun AlbumGrid(
    entries: List<DirEntry>,
    onOpenDir: (File) -> Unit,
    onOpenFile: (String) -> Unit,
    onLongPress: (DirEntry) -> Unit,
    topPadding: Dp = 0.dp,
    hasMore: Boolean = false,
    loadingMore: Boolean = false,
    onLoadMore: () -> Unit = {},
) {
    val gridState = rememberLazyStaggeredGridState()
    // 列数直接读持久化设置（在设置页用滑动条调整），不再做双指缩放。

    // ---- 触底检测：最后一条已可见就请求下一批（与 LazyColumn 同逻辑）----
    LaunchedEffect(gridState, hasMore, loadingMore, AppSettingsStore.albumColumns) {
        snapshotFlow {
            val info = gridState.layoutInfo
            val lastVisible = info.visibleItemsInfo.lastOrNull()?.index ?: -1
            lastVisible to (info.totalItemsCount - 1)
        }.distinctUntilChanged()
            .collect { (lastVisible, lastItem) ->
                if (hasMore && !loadingMore && lastVisible >= lastItem - 1) onLoadMore()
            }
    }

    LazyVerticalStaggeredGrid(
        columns = StaggeredGridCells.Fixed(AppSettingsStore.albumColumns),
        state = gridState,
        horizontalArrangement = Arrangement.spacedBy(10.dp),
        verticalItemSpacing = 10.dp,
        contentPadding = PaddingValues(
            start = 16.dp, end = 16.dp,
            top = topPadding + 8.dp, bottom = 8.dp,
        ),
        modifier = Modifier.fillMaxSize(),
    ) {
        itemsIndexedGrid(entries, key = { _, e -> e.file.absolutePath }) { _, entry ->
            AlbumCard(
                entry = entry,
                onClick = {
                    if (entry.isDirectory) onOpenDir(entry.file)
                    else onOpenFile(entry.file.absolutePath)
                },
                onLongClick = { onLongPress(entry) },
            )
        }

        // ---- 分页底部行（横跨整行）----
        if (hasMore || loadingMore) {
            item(key = "album_load_more_footer", span = StaggeredGridItemSpan.FullLine) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.Center,
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(vertical = 14.dp),
                ) {
                    if (loadingMore) {
                        LoadingIndicator(modifier = Modifier.size(20.dp))
                        Spacer(Modifier.width(10.dp))
                    }
                    Text(
                        if (loadingMore) stringResource(R.string.loading_more)
                        else stringResource(R.string.load_more_hint),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }
        }
    }
}

/**
 * 专辑模式卡片：OutlinedCard，内容竖向 = 封面 → 标题（粗体）→ 作者（细体）→
 * 一行两个胶囊（扩展名 + 时长）。线框 1px（按像素实现）。
 *
 * 文件夹条目在专辑模式同样渲染（保证可进入子目录）：封面块用文件夹图标占位，
 * 标题为目录名，底部用单个「文件夹」胶囊，无作者行。
 */
@Composable
private fun AlbumCard(
    entry: DirEntry,
    onClick: () -> Unit,
    onLongClick: () -> Unit,
) {
    val density = LocalDensity.current
    // 1px 物理像素边框（按像素换算成 Dp，不用固定 dp）
    val hairline = with(density) { 1.toDp() }
    val music = entry.music
    val isError = !entry.isDirectory && music?.readError != null
    val shape = RoundedCornerShape(16.dp)

    OutlinedCard(
        shape = shape,
        border = BorderStroke(
            hairline,
            MaterialTheme.colorScheme.outlineVariant,
        ),
        colors = CardDefaults.outlinedCardColors(
            containerColor = cardContainerColor(isError),
        ),
        modifier = Modifier
            .fillMaxWidth()
            .clip(shape)
            .combinedClickable(
                interactionSource = remember { MutableInteractionSource() },
                indication = ripple(),
                onClick = onClick,
                onLongClick = onLongClick,
            ),
    ) {
        Column(Modifier.padding(10.dp)) {
            // ---- 封面：不设最小宽度，最大宽度限制（见下方二选一说明）----
            // 这里采用「上限 = 卡片宽度 100% 且不超过 160.dp」的折中：封面撑满卡片
            // 宽度，但封顶 160.dp，避免窄屏单列时封面过大、宽屏多列又自然缩小。
            // （二选一里选 160.dp 作绝对上限，更可控。）
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .aspectRatio(1f)
                    .widthIn(max = 160.dp)
                    .align(Alignment.CenterHorizontally)
                    .clip(RoundedCornerShape(12.dp))
                    .background(MaterialTheme.colorScheme.inverseSurface),
                contentAlignment = Alignment.Center,
            ) {
                val bmp = if (AppSettingsStore.showArtwork) music?.artwork else null
                if (!entry.isDirectory && bmp != null) {
                    Image(
                        bitmap = bmp.asImageBitmap(),
                        contentDescription = stringResource(R.string.album_cover),
                        contentScale = ContentScale.Crop,
                        modifier = Modifier.fillMaxSize(),
                    )
                } else {
                    Icon(
                        if (entry.isDirectory) Icons.Rounded.Folder
                        else Icons.Rounded.MusicNote,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.inverseOnSurface,
                        modifier = Modifier.size(40.dp),
                    )
                }
            }

            Spacer(Modifier.height(10.dp))

            // ---- 标题（粗体）----
            Text(
                if (entry.isDirectory) entry.file.name
                else music?.displayTitle ?: entry.file.name.substringBeforeLast('.'),
                style = MaterialTheme.typography.titleSmall,
                fontWeight = FontWeight.Bold,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )

            // ---- 作者（细体）：仅音乐条目----
            if (!entry.isDirectory) {
                Spacer(Modifier.height(2.dp))
                Text(
                    music?.displayArtist ?: stringResource(R.string.unknown_artist),
                    style = MaterialTheme.typography.bodySmall,
                    fontWeight = FontWeight.Normal,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }

            Spacer(Modifier.height(8.dp))

            // ---- 一行：两个胶囊（扩展名 + 时长）----
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                // 扩展名胶囊
                Surface(
                    shape = RoundedCornerShape(10.dp),
                    color = if (isError) MaterialTheme.colorScheme.error.copy(alpha = 0.15f)
                    else MaterialTheme.colorScheme.surfaceContainerHighest,
                ) {
                    Text(
                        if (entry.isDirectory) stringResource(R.string.ext_folder)
                        else entry.file.extension.uppercase()
                            .ifBlank { stringResource(R.string.ext_fallback) },
                        style = MaterialTheme.typography.labelSmall.copy(
                            fontWeight = FontWeight.Bold,
                        ),
                        color = if (isError) MaterialTheme.colorScheme.error
                        else MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp),
                    )
                }
                // 时长胶囊（仅音乐 + 设置开启时长时）
                if (!entry.isDirectory && music != null && AppSettingsStore.showDuration) {
                    Surface(
                        shape = RoundedCornerShape(10.dp),
                        color = MaterialTheme.colorScheme.secondaryContainer,
                    ) {
                        Text(
                            formatDuration(music.durationMs),
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSecondaryContainer,
                            modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp),
                        )
                    }
                }
            }
        }
    }
}

/** 文件夹行：文件夹图标 + 名称 + 右箭头（点击进入下一层，长按弹动作条）。 */
@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
private fun FolderRow(
    dir: File,
    onClick: () -> Unit,
    onLongClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    MorphListCard(
        containerColor = cardContainerColor(isError = false),
        onClick = onClick,
        onLongClick = onLongClick,
        modifier = modifier,
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            modifier = Modifier.padding(horizontal = 14.dp, vertical = 12.dp),
        ) {
            // 文件夹图标底色块（primary 容器色，视觉上与音频行区分）
            Box(
                modifier = Modifier
                    .size(44.dp)
                    .background(
                        MaterialTheme.colorScheme.primaryContainer,
                        RoundedCornerShape(14.dp),
                    ),
                contentAlignment = Alignment.Center,
            ) {
                Icon(
                    Icons.Rounded.Folder,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.onPrimaryContainer,
                )
            }
            Spacer(Modifier.width(14.dp))
            Text(
                dir.name,
                style = MaterialTheme.typography.titleMediumEmphasized,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.weight(1f),
            )
            Icon(
                Icons.AutoMirrored.Rounded.KeyboardArrowRight,
                contentDescription = stringResource(R.string.cd_enter_folder),
                tint = MaterialTheme.colorScheme.outline,
            )
        }
    }
}

/** 填充底色（读取失败行始终用淡 errorContainer）。 */
@Composable
private fun cardContainerColor(isError: Boolean): Color =
    if (isError) MaterialTheme.colorScheme.errorContainer.copy(alpha = 0.4f)
    else MaterialTheme.colorScheme.surfaceContainerLow

/** 描边：无（固定填充式）。 */
@Composable
private fun cardBorder(): BorderStroke? = null

/**
 * 列表卡片：按下时圆角在 baseCorner ↔ pressedCorner 之间弹簧过渡，
 * 与设置页 MorphCard 同参数；相比设置页版支持 onLongClick，且波纹裁进
 * 圆角轮廓（clip 在 combinedClickable 之前）。
 *
 * 列表场景不挂 animateDpAsState 的高度/缩放，只动圆角，避免逐帧重组开销。
 */
@Composable
private fun MorphListCard(
    containerColor: Color,
    onClick: () -> Unit,
    onLongClick: () -> Unit,
    modifier: Modifier = Modifier,
    baseCorner: Dp = 20.dp,
    pressedCorner: Dp = 6.dp,
    content: @Composable () -> Unit,
) {
    val interaction = remember { MutableInteractionSource() }
    val pressed by interaction.collectIsPressedAsState()
    val corner by animateDpAsState(
        targetValue = if (pressed) pressedCorner else baseCorner,
        animationSpec = spring(
            dampingRatio = 0.7f,
            stiffness = Spring.StiffnessMediumLow,
        ),
        label = "morphListCardCorner",
    )
    val shape = RoundedCornerShape(corner)

    Card(
        shape = shape,
        colors = CardDefaults.cardColors(containerColor = containerColor),
        border = cardBorder(),
        modifier = modifier
            .clip(shape)
            .combinedClickable(
                interactionSource = interaction,
                indication = ripple(),
                onClick = onClick,
                onLongClick = onLongClick,
            ),
    ) {
        content()
    }
}

/**
 * 音频文件行：封面缩略图 + 标题/艺术家 + 扩展名徽标（+ 可选时长胶囊）。
 *
 * 标签尚未解析完成（music=null）时先用文件名兜底显示，
 * 解析完成后原地替换（渐进加载体验）。
 */
@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
private fun MusicRow(
    entry: DirEntry,
    onClick: () -> Unit,
    onLongClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val music = entry.music
    MorphListCard(
        containerColor = cardContainerColor(music?.readError != null),
        onClick = onClick,
        onLongClick = onLongClick,
        modifier = modifier,
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            modifier = Modifier.padding(12.dp),
        ) {
            // 内嵌封面直接显示；无封面时用动态取色的深色块 + 音符
            ArtworkImage(
                bitmap = if (AppSettingsStore.showArtwork) music?.artwork else null,
                size = 52.dp,
            )
            Spacer(Modifier.width(14.dp))
            Column(Modifier.weight(1f)) {
                Text(
                    // 标题兜底链：标签标题 -> 去扩展名的文件名
                    music?.displayTitle ?: entry.file.name.substringBeforeLast('.'),
                    style = MaterialTheme.typography.titleMediumEmphasized,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                Text(
                    if (music != null) "${music.displayArtist} · ${music.displayAlbum}"
                    else entry.file.name,
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
            Spacer(Modifier.width(8.dp))

            // ---- 扩展名徽标（替代原来的警告感叹号） ----
            // 读取失败时用 error 色提示，但不再占用一个感叹号图标位。
            Surface(
                shape = RoundedCornerShape(8.dp),
                color = if (music?.readError != null)
                    MaterialTheme.colorScheme.error.copy(alpha = 0.15f)
                else MaterialTheme.colorScheme.surfaceContainerHighest,
            ) {
                Text(
                    entry.file.extension.uppercase()
                        .ifBlank { stringResource(R.string.ext_fallback) },
                    style = MaterialTheme.typography.labelSmall.copy(
                        fontWeight = FontWeight.Bold,
                    ),
                    color = if (music?.readError != null)
                        MaterialTheme.colorScheme.error
                    else MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(horizontal = 6.dp, vertical = 3.dp),
                )
            }

            // ---- 时长胶囊（可在设置里关闭） ----
            if (music != null && AppSettingsStore.showDuration) {
                Spacer(Modifier.width(6.dp))
                Surface(
                    shape = RoundedCornerShape(12.dp),
                    color = MaterialTheme.colorScheme.secondaryContainer,
                ) {
                    Text(
                        formatDuration(music.durationMs),
                        style = MaterialTheme.typography.labelMedium,
                        color = MaterialTheme.colorScheme.onSecondaryContainer,
                        modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp),
                    )
                }
            }
        }
    }
}

/** 权限引导卡片：解释为何需要「所有文件访问」，一键跳设置。 */
@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
private fun PermissionCard(onGrant: () -> Unit) {
    Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
        Card(
            shape = RoundedCornerShape(32.dp),
            colors = CardDefaults.cardColors(
                containerColor = MaterialTheme.colorScheme.primaryContainer,
            ),
            modifier = Modifier
                .padding(24.dp)
                .animateContentSize(),
        ) {
            Column(
                horizontalAlignment = Alignment.CenterHorizontally,
                modifier = Modifier.padding(28.dp),
            ) {
                Icon(
                    Icons.Rounded.FolderOpen,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.onPrimaryContainer,
                    modifier = Modifier.size(56.dp),
                )
                Spacer(Modifier.height(16.dp))
                Text(
                    stringResource(R.string.perm_title),
                    style = MaterialTheme.typography.titleLargeEmphasized,
                    color = MaterialTheme.colorScheme.onPrimaryContainer,
                )
                Spacer(Modifier.height(8.dp))
                Text(
                    stringResource(R.string.perm_body),
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onPrimaryContainer,
                )
                Spacer(Modifier.height(20.dp))
                FilledTonalButton(
                    onClick = onGrant,
                    shapes = ButtonDefaults.shapes(),
                ) {
                    Text(stringResource(R.string.perm_grant))
                }
            }
        }
    }
}

/** 空态：目录里没有音频 / 搜索无结果。 */
@Composable
private fun EmptyState(hasQuery: Boolean) {
    Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
        Column(horizontalAlignment = Alignment.CenterHorizontally) {
            Icon(
                if (hasQuery) Icons.Rounded.SearchOff else Icons.Rounded.LibraryMusic,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.outline,
                modifier = Modifier.size(64.dp),
            )
            Spacer(Modifier.height(16.dp))
            Text(
                if (hasQuery) stringResource(R.string.empty_no_match)
                else stringResource(R.string.empty_no_music),
                style = MaterialTheme.typography.titleMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            if (!hasQuery) {
                Spacer(Modifier.height(4.dp))
                Text(
                    stringResource(R.string.empty_browse_hint),
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.outline,
                )
            }
        }
    }
}

/**
 * 分享一个文件。
 *
 * 用 androidx FileProvider 生成 content:// URI（直接传 file:// 在 Android 7+
 * 会抛 FileUriExposedException）。FileProvider 已在 Manifest 中注册，
 * 路径配置见 res/xml/file_paths.xml（开放整个外部存储）。
 *
 * @param title chooser 标题，由调用方用 stringResource 生成
 *              （本函数非 Composable，拿不到资源）。
 */
private fun shareFile(
    context: Context,
    file: File,
    title: String,
    mime: String = "audio/*",
) {
    runCatching {
        val uri = FileProvider.getUriForFile(
            context,
            "${context.packageName}.fileprovider",
            file,
        )
        val intent = Intent(Intent.ACTION_SEND).apply {
            type = mime
            putExtra(Intent.EXTRA_STREAM, uri)
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
        }
        context.startActivity(Intent.createChooser(intent, title))
    }
}