package myzxapp2.music_editor.ui.screens

import android.content.Context
import android.content.Intent
import android.net.Uri
import android.provider.Settings as AndroidSettings
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.animateContentSize
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.expandVertically
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.background
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.Arrangement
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
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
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
import androidx.compose.material.icons.rounded.MoreVert
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material.icons.rounded.SearchOff
import androidx.compose.material.icons.rounded.Settings
import androidx.compose.material.icons.rounded.Share
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.FilledTonalButton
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
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.blur
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.core.content.FileProvider
import androidx.lifecycle.compose.collectAsStateWithLifecycle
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
 * ============================================================================
 * 目录浏览页 —— 参考应用「音乐标签」的主界面（文件管理器式）
 * ============================================================================
 *
 * 本轮改造要点（对齐用户的布局要求）：
 *  1. **顶栏改为固定静态结构**，不再用 LargeFlexibleTopAppBar 滚动折叠：
 *     一行「↑ 返回上一层 + 标题 + 搜索 + 菜单」，下方一条 1px 分割线
 *     （完全对应参考 XML 的 MaterialButton + MaterialDivider 1px 组合）；
 *  2. **搜索框收进顶栏**：点搜索图标展开，列表一滑动就自动收起；
 *  3. **重新加载 / 搜索 / 设置 都进菜单**，顶栏不再有刷新按钮；
 *  4. **列表项去掉逐项弹簧入场**（原动画在快速滑动时导致掉帧，已删除）；
 *  5. **读取标签时叠半透明纱幕**（不再用 RenderEffect 模糊——那会让 GPU
 *     每帧对全列表离屏模糊，滑动必卡），上层叠 LoadingIndicator（视觉）
 *     + LinearWavyProgressIndicator（真实进度 done/total）；
 *  6. **长按音乐文件**弹底部动作条：重命名 / 分享 / 删除；
 *  7. 音乐行右侧用**扩展名**（MP3 / FLAC…）替代原来的警告感叹号；
 *  8. 封面缩略图：有内嵌封面直接用，没有则用动态取色的深色占位块。
 *
 * @param onOpenFile     点击音频文件回调（携带绝对路径，导航到编辑页）
 * @param onOpenSettings 打开设置页
 */
@OptIn(ExperimentalMaterial3Api::class, ExperimentalMaterial3ExpressiveApi::class)
@Composable
fun MusicListScreen(
    viewModel: MusicViewModel,
    onOpenFile: (String) -> Unit,
    onOpenSettings: () -> Unit,
) {
    val context = LocalContext.current
    val density = LocalDensity.current
    val focusManager = LocalFocusManager.current

    val uiState by viewModel.uiState.collectAsStateWithLifecycle()
    val entries by viewModel.visibleEntries.collectAsStateWithLifecycle()
    val query by viewModel.query.collectAsStateWithLifecycle()
    val currentDir by viewModel.currentDir.collectAsStateWithLifecycle()

    // 列表状态：滑动中要自动收起顶栏里的搜索框
    val listState = rememberLazyListState()

    // 顶栏搜索框是否展开
    var searchOpen by remember { mutableStateOf(false) }

    // 长按动作条相关状态
    var actionTarget by remember { mutableStateOf<DirEntry?>(null) }
    var renameTarget by remember { mutableStateOf<DirEntry?>(null) }
    var deleteTarget by remember { mutableStateOf<DirEntry?>(null) }
    val sheetState = rememberModalBottomSheetState()

    val isRoot = viewModel.isAtRoot()
    val dirTitle = if (isRoot) "内部存储" else currentDir.name

    val loading = uiState is MusicViewModel.UiState.Loading
    // 遮罩方案由设置决定（外观 → 加载遮罩）：
    //   TRANSLUCENT = 半透明纱幕（默认，开销≈0）
    //   BLUR        = RenderEffect 高斯模糊（好看；每帧离屏渲染，大列表会掉帧，
    //                 且只在【加载期间】启用，加载完立刻撤掉，不影响滑动）
    //   NONE        = 不遮罩，只留中间加载面板
    val scrimMode = AppSettingsStore.loadingScrimMode

    // 设置里改了「加载内嵌封面」后要重扫当前目录才看得出效果
    // （开→补出缩略图，关→立刻清掉）。首次组合不触发，同 showHiddenFiles 的处理。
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

    // 列表一开始滑动就收起搜索框（并清掉焦点/键盘）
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

    Scaffold(
        modifier = Modifier.fillMaxSize(),
        // 顶栏自己处理状态栏 insets，避免 Scaffold 重复补一次
        contentWindowInsets = WindowInsets(0, 0, 0, 0),
        topBar = {
            // ------------------------------------------------------------
            // 静态顶栏：返回(↑) + 标题 + 搜索 + 菜单，下方 1px 分割线
            // ------------------------------------------------------------
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .background(MaterialTheme.colorScheme.surfaceContainer)
                    .statusBarsPadding()
                    // 状态栏下方再留 16dp（原 10dp + 6dp），顶栏内容不贴边
                    .padding(top = 16.dp),
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 4.dp, vertical = 4.dp),
                ) {
                    // 「↑」回到上一层目录（存储根目录隐藏，因为没有更上层）
                    if (!isRoot) {
                        IconButton(onClick = { viewModel.goUp() }) {
                            Icon(
                                Icons.Rounded.ArrowUpward,
                                contentDescription = "上一层目录",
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
                                if (s.total == 0) "正在打开目录…" else "读取标签 ${s.done}/${s.total}"
                            MusicViewModel.UiState.Ready -> {
                                val dirs = entries.count { it.isDirectory }
                                val songs = entries.count { !it.isDirectory }
                                "$dirs 个文件夹 · $songs 首音乐"
                            }
                            MusicViewModel.UiState.NeedPermission -> "需要文件访问权限"
                        }
                        Text(
                            stat,
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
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
                    ) {
                        Icon(Icons.Rounded.Search, contentDescription = "搜索本目录")
                    }

                    MenuButton(
                        onReload = { viewModel.refresh() },
                        onSearch = { searchOpen = true },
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
                        placeholder = { Text("搜索本目录…") },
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

                // ---- 顶栏底部分割线：严格 1px（上方留 2dp 间距，不贴搜索框/按钮） ----
                HorizontalDivider(
                    modifier = Modifier.padding(top = 2.dp),
                    thickness = hairline,
                    color = MaterialTheme.colorScheme.outlineVariant,
                )
            }
        },
    ) { padding ->
        Box(
            modifier = Modifier
                .fillMaxSize()
                .padding(padding),
        ) {
            // ============================================================
            // 主体内容：加载期间的表现由设置里的「加载遮罩」决定。
            // BLUR 时才给整块内容挂 RenderEffect（离屏模糊），
            // 加载结束 loading=false → blurRadiusPx 归 0 → 修饰符不挂，
            // 滑动期永远零额外开销。
            // ============================================================
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .then(
                        // BLUR 方案：加载期间给整块内容挂离屏模糊
                        if (loading && scrimMode == ScrimMode.BLUR) Modifier.blur(18.dp)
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
                        )
                    }
                }
            }

            // ---- 加载遮罩（仅 TRANSLUCENT 方案）：纯色半透明 Box，淡入淡出，GPU 开销≈0 ----
            AnimatedVisibility(
                visible = loading && scrimMode == ScrimMode.TRANSLUCENT,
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
                visible = loading,
                enter = fadeIn(tween(200)),
                exit = fadeOut(tween(200)),
                modifier = Modifier.align(Alignment.Center),
            ) {
                val s = uiState as? MusicViewModel.UiState.Loading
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
                            text = if (s == null || s.total == 0) "正在打开目录…"
                            else "正在读取标签 ${s.done}/${s.total}",
                            style = MaterialTheme.typography.titleSmallEmphasized,
                        )
                        Spacer(Modifier.height(4.dp))
                        Text(
                            text = "已读取的文件会先显示在列表中",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                        Spacer(Modifier.height(14.dp))
                        // 真实进度层：波浪进度条（确定性 / 不确定两种形态）
                        if (s != null && s.total > 0) {
                            LinearWavyProgressIndicator(
                                progress = { s.done.toFloat() / s.total },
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
    // 长按动作条：重命名 / 分享 / 删除
    // ----------------------------------------------------------------
    actionTarget?.let { target ->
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
                        title = "重命名文件",
                    ) {
                        renameTarget = target
                        actionTarget = null
                    }
                }
                // 分享
                SheetAction(
                    icon = { Icon(Icons.Rounded.Share, null) },
                    title = "分享文件",
                ) {
                    shareFile(context, target.file)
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
                    title = "删除文件",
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
            title = { Text("重命名文件") },
            text = {
                OutlinedTextField(
                    value = text,
                    onValueChange = { text = it },
                    singleLine = true,
                    label = { Text("文件名（含扩展名）") },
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
                ) { Text("确定") }
            },
            dismissButton = {
                TextButton(onClick = { renameTarget = null }) { Text("取消") }
            },
        )
    }

    // ----------------------------------------------------------------
    // 删除确认对话框（不可撤销，必须二次确认）
    // ----------------------------------------------------------------
    deleteTarget?.let { target ->
        AlertDialog(
            onDismissRequest = { deleteTarget = null },
            title = { Text("删除文件") },
            text = { Text("确定要永久删除「${target.file.name}」吗？此操作不可撤销。") },
            confirmButton = {
                TextButton(
                    onClick = {
                        viewModel.deleteFile(target.file.absolutePath)
                        deleteTarget = null
                    },
                ) { Text("删除", color = MaterialTheme.colorScheme.error) }
            },
            dismissButton = {
                TextButton(onClick = { deleteTarget = null }) { Text("取消") }
            },
        )
    }
}

/**
 * 顶栏右侧的「菜单」按钮。
 * 原来直接摆在顶栏上的"重新加载"和"过滤本目录"都收进这里，
 * 顶栏只留一个入口，视觉更干净（符合参考应用的 Toolbar 结构）。
 */
@Composable
private fun MenuButton(
    onReload: () -> Unit,
    onSearch: () -> Unit,
    onSettings: () -> Unit,
) {
    var expanded by remember { mutableStateOf(false) }
    Box {
        IconButton(onClick = { expanded = true }) {
            Icon(Icons.Rounded.MoreVert, contentDescription = "菜单")
        }
        DropdownMenu(expanded = expanded, onDismissRequest = { expanded = false }) {
            DropdownMenuItem(
                text = { Text("搜索") },
                leadingIcon = { Icon(Icons.Rounded.Search, null) },
                onClick = {
                    expanded = false
                    onSearch()
                },
            )
            DropdownMenuItem(
                text = { Text("重新加载") },
                leadingIcon = { Icon(Icons.Rounded.Refresh, null) },
                onClick = {
                    expanded = false
                    onReload()
                },
            )
            DropdownMenuItem(
                text = { Text("设置") },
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
 * 【性能说明】按用户要求，列表项的**所有动画都已彻底删除**：
 * 既没有逐项的 Animatable 弹簧入场，也没有 animateItem() 的位移/淡变。
 * 滚动、过滤、增删时列表都只做瞬时布局，零动画开销，滑动最顺。
 */
@Composable
private fun DirList(
    entries: List<DirEntry>,
    listState: LazyListState,
    onOpenDir: (File) -> Unit,
    onOpenFile: (String) -> Unit,
    onLongPress: (DirEntry) -> Unit,
) {
    // 外层 Box：LazyColumn + 右侧快速滚动条叠在一起
    Box(Modifier.fillMaxSize()) {
        LazyColumn(
            state = listState,
            contentPadding = PaddingValues(horizontal = 16.dp, vertical = 8.dp),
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
        }

        // ---- 快速滚动条（对齐参考应用 FastScrollRecyclerView）----
        // 气泡标签用条目名首字（文件夹名 / 歌名），中文取首字、英文取首字母大写。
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
            modifier = Modifier.align(Alignment.CenterEnd),
        )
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
    Card(
        shape = RoundedCornerShape(20.dp),
        colors = CardDefaults.cardColors(
            containerColor = MaterialTheme.colorScheme.surfaceContainer,
        ),
        modifier = modifier.combinedClickable(
            onClick = onClick,
            onLongClick = onLongClick,
        ),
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
                contentDescription = "进入文件夹",
                tint = MaterialTheme.colorScheme.outline,
            )
        }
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
    Card(
        shape = RoundedCornerShape(20.dp),
        colors = CardDefaults.cardColors(
            containerColor = if (music?.readError == null)
                MaterialTheme.colorScheme.surfaceContainerLow
            else MaterialTheme.colorScheme.errorContainer.copy(alpha = 0.4f),
        ),
        modifier = modifier.combinedClickable(
            onClick = onClick,
            onLongClick = onLongClick,
        ),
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
                    entry.file.extension.uppercase().ifBlank { "FILE" },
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

/** 权限引导卡片：解释为何需要"所有文件访问"，一键跳设置。 */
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
                    "需要文件访问权限",
                    style = MaterialTheme.typography.titleLargeEmphasized,
                    color = MaterialTheme.colorScheme.onPrimaryContainer,
                )
                Spacer(Modifier.height(8.dp))
                Text(
                    "音乐标签需要浏览存储目录并直接读写音频文件来编辑内嵌标签，请授予「所有文件访问」权限。",
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onPrimaryContainer,
                )
                Spacer(Modifier.height(20.dp))
                FilledTonalButton(onClick = onGrant) { Text("去授权") }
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
                if (hasQuery) "没有匹配的条目" else "这个目录里没有音乐",
                style = MaterialTheme.typography.titleMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            if (!hasQuery) {
                Spacer(Modifier.height(4.dp))
                Text(
                    "进入子文件夹继续浏览，或点左上角 ↑ 返回上一层",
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
 */
private fun shareFile(context: Context, file: File) {
    runCatching {
        val uri = FileProvider.getUriForFile(
            context,
            "${context.packageName}.fileprovider",
            file,
        )
        val intent = Intent(Intent.ACTION_SEND).apply {
            type = "audio/*"
            putExtra(Intent.EXTRA_STREAM, uri)
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
        }
        context.startActivity(Intent.createChooser(intent, "分享「${file.name}」"))
    }
}
