package myzxapp2.music_editor.ui.screens

import android.content.Intent
import android.graphics.Bitmap
import android.widget.Toast
import android.graphics.BitmapFactory
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.animate
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.rounded.AddPhotoAlternate
import androidx.compose.material.icons.rounded.Delete
import androidx.compose.material.icons.rounded.MusicNote
import androidx.compose.material.icons.rounded.Save
import androidx.compose.material.icons.rounded.Share
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material.icons.rounded.TravelExplore
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularWavyProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.IconButtonDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.nestedscroll.NestedScrollConnection
import androidx.compose.ui.input.nestedscroll.NestedScrollSource
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.core.content.FileProvider
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.stringResource
import myzxapp2.music_editor.R
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.Velocity
import androidx.compose.ui.unit.dp
import java.io.File
import java.io.FileOutputStream
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import myzxapp2.music_editor.data.OnlineTagSearch
import myzxapp2.music_editor.data.SaveRequest
import myzxapp2.music_editor.ui.MusicViewModel
import myzxapp2.music_editor.ui.components.formatDuration
import myzxapp2.music_editor.ui.components.formatSize

/**
 * ============================================================================
 * 标签编辑页 —— 对应参考应用 SongDetailActivity
 * ============================================================================
 *
 * 【本次改版的两大变化】
 *
 * 1. 封面折叠头（等价于 View 体系的 CollapsingToolbarLayout）：
 *    参考 XML：ImageView(150dp, centerCrop, parallax 0.7) +
 *    MaterialToolbar(pin) + contentScrim。
 *    这里用【纯 Compose】实现，不需要混合 ViewBinding：
 *      - 头部总高 = 状态栏 + 封面区（展开 220dp -> 折叠 64dp）；
 *      - nestedScroll 连接：向上滑先"吃掉"滚动量折叠头部（scroll），
 *        向下滑且内容已到顶时立刻展开头部（enterAlways）；
 *      - 松手时弹簧吸附到全展开/全折叠（snap）；
 *      - 封面图 translationY = 折叠量 * 0.3：
 *        头部本身上移 1.0x，图片相对头部下移 0.3x，
 *        净移动 0.7x —— 正是 parallaxMultiplier=0.7 的视差效果；
 *      - contentScrim：折叠比例越大，surface 色遮罩越不透明，
 *        保证折叠后标题文字可读；
 *      - Toolbar pin 在头部顶端：返回键常驻，
 *        折叠标题随进度淡入、展开大标题随进度淡出（居中对齐）。
 *
 * 2. 不再分"基本/详细/歌词"三组 —— 所有字段放进一条大滑动栏，
 *    从上往下依次：联网匹配 -> 基本信息 -> 详细信息 -> 歌词。
 *
 * 另外实现了参考应用的招牌功能"搜索音乐直接填入信息"：
 *    进入页面自动按文件名猜词搜索 iTunes 源；
 *    点选结果 -> 标签立即填入表单 + 后台下载封面作为新图。
 */
@OptIn(ExperimentalMaterial3Api::class, ExperimentalMaterial3ExpressiveApi::class)
@Composable
fun TagEditorScreen(
    viewModel: MusicViewModel,
    path: String,
    onBack: () -> Unit,
    onOpenOnlineSearch: (String) -> Unit,
) {
    val context = LocalContext.current
    val density = LocalDensity.current
    val saving by viewModel.saving.collectAsStateWithLifecycle()

    // ---- 编辑页数据源：先取列表缓存，取不到再从磁盘直接读 ----
    // 【为什么需要这层兜底】列表里的标签是"渐进解析"的：用户可能在某首歌
    // 还没解析完时就点进来（music == null），或者该文件在列表里读取失败。
    // 这时如果直接判 null 退出，就会出现"已经编辑过的文件读不出信息"。
    // 因此这里先同步取缓存，命中不了则在 LaunchedEffect 里异步读盘。
    var cached by remember(path) {
        mutableStateOf(viewModel.findByPath(path))
    }
    var diskLoading by remember(path) { mutableStateOf(false) }
    LaunchedEffect(path) {
        if (cached == null) {
            diskLoading = true
            cached = viewModel.loadMusicFile(path)
            diskLoading = false
        }
    }

    // 文件确实不存在（被删除）才退回；磁盘读取中先显示加载态
    val file = cached
    if (file == null) {
        // 磁盘读取中：给出明确的"正在读取"反馈，避免用户以为卡死
        if (diskLoading) {
            Box(
                modifier = Modifier.fillMaxSize(),
                contentAlignment = Alignment.Center,
            ) {
                Column(horizontalAlignment = Alignment.CenterHorizontally) {
                    CircularWavyProgressIndicator(Modifier.size(48.dp))
                    Spacer(Modifier.height(12.dp))
                    Text(
                        stringResource(R.string.editor_reading),
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }
        } else {
            LaunchedEffect(Unit) { onBack() }
        }
        return
    }

    // ------------------------------------------------------------------
    // 编辑状态：初始值来自文件现有标签
    // ------------------------------------------------------------------
    // 注意 key 里带上了 file：磁盘兜底读完（null -> 有值）要重建初始状态
    var tag by remember(path, file) { mutableStateOf(file.tag) }
    var newArtwork by remember(path) { mutableStateOf<Bitmap?>(null) }
    var removeArtwork by remember(path) { mutableStateOf(false) }

    // 在线搜索面板状态（ViewModel 持有，跨重组存活）
    val onlineSearching by viewModel.onlineSearching.collectAsStateWithLifecycle()
    val onlineResults by viewModel.onlineResults.collectAsStateWithLifecycle()
    val onlineSearched by viewModel.onlineSearched.collectAsStateWithLifecycle()
    val applyingResult by viewModel.applyingResult.collectAsStateWithLifecycle()
    // 搜索词：默认用"标题+艺术家"，没有标签时用文件名清洗猜测
    var searchKeyword by remember(path, file) {
        mutableStateOf(
            listOf(file.tag.title, file.tag.artist).filter { it.isNotBlank() }
                .joinToString(" ").ifBlank { OnlineTagSearch.guessKeyword(file.fileName) }
        )
    }

    // 进入页面自动联网匹配一次（后台预热，参考应用打开歌曲即自动搜索）。
    // 按优先级尝试多组词（标题+艺术家 → 专辑+艺术家 → 专辑 → 文件名猜测），
    // 结果供独立搜索页（OnlineSearchScreen）整页展示。
    LaunchedEffect(path, file) {
        viewModel.resetOnlineSearch()
        viewModel.searchOnline(
            listOf(
                listOf(file.tag.title, file.tag.artist).filter { it.isNotBlank() }.joinToString(" "),
                listOf(file.tag.album, file.tag.artist).filter { it.isNotBlank() }.joinToString(" "),
                file.tag.album,
                OnlineTagSearch.guessKeyword(file.fileName),
            )
        )
    }

    // 消费搜索页回传的选中结果（等价参考应用 onActivityResult）。
    // 【重要坑位】不能把消费逻辑放本页 LaunchedEffect：
    //   1. pop 转场期间编辑页 NavBackStackEntry 处于 CREATED（非 STARTED），
    //      collectAsStateWithLifecycle 根本收不到 pickedOnlineResult；
    //   2. 本页 remember(file) 的状态在导航离开时可能被丢弃，
    //      效果跑一半被取消就前功尽弃。
    // 因此下载封面+歌词全部由 ViewModel 作用域完成（见 applyOnlineResult），
    // 下载结果放 ViewModel 的 appliedResult 里，本页只负责"有结果就消费"。
    // 该 StateFlow 常驻，编辑页哪怕晚几帧恢复也不会丢事件。
    val appliedResult by viewModel.appliedResult.collectAsStateWithLifecycle()
    LaunchedEffect(appliedResult) {
        val applied = appliedResult ?: return@LaunchedEffect
        // 只消费属于本文件的结果（防串页）
        if (applied.path != path) return@LaunchedEffect
        viewModel.consumeAppliedResult()
        tag = applied.tag
        if (applied.artwork != null) {
            newArtwork = applied.artwork
            removeArtwork = false
        }
        // 四种组合各对应一条 strings.xml 文案（含/不含封面 × 有/无歌词）
        val reason = applied.lyricError.ifBlank {
            context.getString(R.string.unknown_reason)
        }
        viewModel.message.value = when {
            applied.artwork != null && applied.lyrics.isNotBlank() ->
                context.getString(R.string.applied_full, applied.result.title)
            applied.artwork == null && applied.lyrics.isNotBlank() ->
                context.getString(R.string.applied_no_artwork, applied.result.title)
            applied.artwork != null ->
                context.getString(R.string.applied_no_lyric, applied.result.title, reason)
            else ->
                context.getString(R.string.applied_neither, applied.result.title, reason)
        }
    }

    // 系统照片选择器：手动选一张新封面
    val pickImage = rememberLauncherForActivityResult(
        ActivityResultContracts.PickVisualMedia()
    ) { uri ->
        if (uri != null) {
            runCatching {
                context.contentResolver.openInputStream(uri)?.use {
                    BitmapFactory.decodeStream(it)
                }
            }.getOrNull()?.let {
                newArtwork = it
                removeArtwork = false
            }
        }
    }

    // ------------------------------------------------------------------
    // 【编辑页封面不压缩】列表批量缓存里的封面是 256px + RGB_565 的
    // 低质量缩略图（那是给主页面列表滑动用的），铺到顶部大图会发糊。
    // 这里单独后台补一次「原始分辨率 + ARGB_8888」解码。
    // 用独立状态而不是改写 file.artwork：避免 MusicFile.copy 触发
    // 自身 key 变化导致无限重启（只以 path 为 key，进页解码一次）。
    // ------------------------------------------------------------------
    var hdArtwork by remember(path) { mutableStateOf<Bitmap?>(null) }
    LaunchedEffect(path) {
        val f = File(path)
        if (f.isFile) hdArtwork = viewModel.loadFullArtwork(path)
    }

    // 当前应显示的封面：新选图 > 原图高清版 > 列表缩略图 > 渐变占位
    val shownArtwork = if (removeArtwork) newArtwork else newArtwork ?: hdArtwork ?: file.artwork

    // ------------------------------------------------------------------
    // 折叠头部的几何参数（全部换算成 px 参与滚动计算）
    // ------------------------------------------------------------------
    val statusBarPx = with(density) {
        WindowInsets.statusBars.getTop(this).toFloat()
    }
    // 封面区展开高度 220dp（对应参考 XML 的 150dp ImageView，放大更沉浸）
    val expandedPx = with(density) { 220.dp.toPx() }
    // 折叠后只剩 Toolbar 高度 64dp（?attr/actionBarSize 的 MD3 等价）
    val collapsedPx = with(density) { 64.dp.toPx() }
    // 最大可折叠量 = 展开 - 折叠
    val maxOffset = expandedPx - collapsedPx

    // 当前折叠量（0=全展开，maxOffset=全折叠）
    var collapseOffset by remember { mutableFloatStateOf(0f) }
    // 折叠比例 0..1，驱动 scrim / 标题交叉淡变 / 视差
    val fraction = (collapseOffset / maxOffset).coerceIn(0f, 1f)

    val scrollState = rememberScrollState()

    // ---- 嵌套滚动连接：实现 scroll|enterAlways 的折叠语义 ----
    val connection = remember(maxOffset) {
        object : NestedScrollConnection {
            // enterAlways：向下滑（delta>0）时，只要内容已在顶部
            // （scrollState.value==0），就先展开头部再滚内容。
            // 注意必须放在 onPreScroll —— onPostScroll 只在内容滚到边界
            // 后才会带着剩余量回调，而内容在顶部时根本不会向上"预滚"，
            // 那样头部永远展不开。
            override fun onPreScroll(available: Offset, source: NestedScrollSource): Offset {
                val delta = available.y
                if (delta < 0f) {
                    // 向上滑：优先折叠头部，剩余滚动量才给内容（scroll 标志）
                    val old = collapseOffset
                    collapseOffset = (collapseOffset - delta).coerceIn(0f, maxOffset)
                    // 返回负值 = 头部消耗掉的滚动量
                    return Offset(0f, -(collapseOffset - old))
                }
                if (delta > 0f && scrollState.value == 0) {
                    // 向下滑且内容已到顶：立刻展开头部（enterAlways 标志）
                    val old = collapseOffset
                    collapseOffset = (collapseOffset - delta).coerceIn(0f, maxOffset)
                    return Offset(0f, -(collapseOffset - old))
                }
                return Offset.Zero
            }

            // 惯性滑动结束后同样处理剩余速度（简化：不消耗，交给 snap）
            override suspend fun onPreFling(available: Velocity): Velocity = Velocity.Zero
        }
    }

    // ---- snap：滚动停止时弹簧吸附到最近端点（全展开或全折叠） ----
    LaunchedEffect(scrollState, maxOffset) {
        snapshotFlow { scrollState.isScrollInProgress }.collect { inProgress ->
            if (!inProgress && collapseOffset > 0f && collapseOffset < maxOffset) {
                // 目标：过半折叠 -> 吸到全折叠；否则弹回全展开
                val target = if (fraction > 0.5f) maxOffset else 0f
                animate(
                    initialValue = collapseOffset,
                    targetValue = target,
                    animationSpec = spring(dampingRatio = 0.8f, stiffness = 500f),
                ) { value, _ -> collapseOffset = value }
            }
        }
    }

    // 头部当前总高（状态栏 + 封面区剩余高度），内容区用它做顶部留白
    val headerHeightDp = with(density) { (statusBarPx + expandedPx - collapseOffset).toDp() }

    Scaffold(
        // 头部自己处理状态栏 insets，Scaffold 不再重复加
        contentWindowInsets = WindowInsets(0, 0, 0, 0),
        bottomBar = {
            // ---- 底部保存栏：左侧音频信息，右侧 MD3E 形变保存按钮 ----
            Surface(color = MaterialTheme.colorScheme.surfaceContainer) {
                Column {
                    // 1px 分割线（物理像素换算，对齐参考 XML 的 MaterialDivider 1px）
                    HorizontalDivider(
                        thickness = with(density) { 1.toDp() },
                        color = MaterialTheme.colorScheme.outlineVariant,
                    )
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 20.dp, vertical = 12.dp),
                    ) {
                        Column(Modifier.weight(1f)) {
                            Text(
                                file.format,
                                style = MaterialTheme.typography.labelLarge,
                                color = MaterialTheme.colorScheme.primary,
                            )
                            Text(
                                stringResource(
                                    R.string.editor_meta_line,
                                    formatDuration(file.durationMs),
                                    file.bitrateKbps,
                                    formatSize(file.sizeBytes),
                                ),
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                        Button(
                            onClick = {
                                viewModel.save(
                                    path,
                                    SaveRequest(tag, newArtwork, removeArtwork),
                                    onSaved = onBack,
                                )
                            },
                            enabled = !saving,
                            // MD3E：按下时按钮形状自动形变
                            shapes = ButtonDefaults.shapes(),
                        ) {
                            // 保存中：波浪圆环与保存图标交叉缩放淡变
                            AnimatedContent(
                                targetState = saving,
                                transitionSpec = {
                                    (scaleIn(spring()) + fadeIn()) togetherWith
                                        (scaleOut(spring()) + fadeOut())
                                },
                                label = "saveIcon",
                                modifier = Modifier.size(20.dp),
                            ) { isSaving ->
                                if (isSaving) {
                                    CircularWavyProgressIndicator(modifier = Modifier.fillMaxSize())
                                } else {
                                    Icon(
                                        Icons.Rounded.Save,
                                        contentDescription = null,
                                        modifier = Modifier.fillMaxSize(),
                                    )
                                }
                            }
                            Spacer(Modifier.width(8.dp))
                            Text(
                                if (saving) stringResource(R.string.editor_saving)
                                else stringResource(R.string.editor_save),
                            )
                        }
                    }
                }
            }
        },
    ) { padding ->
        // 整体 Box：内容在下层（顶部留白 = 头部高度），折叠头部盖在上层
        Box(
            modifier = Modifier
                .fillMaxSize()
                .padding(bottom = padding.calculateBottomPadding())
                .nestedScroll(connection),
        ) {
            // ============================================================
            // 大滑动栏内容：所有字段一页到底（不再分组切换）
            // ============================================================
            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .verticalScroll(scrollState)
                    .padding(top = headerHeightDp)
                    .padding(horizontal = 20.dp),
            ) {
                Spacer(Modifier.height(12.dp))

                // ---- 读取失败提示：明确告知是"解析失败"而不是"没有标签" ----
                // 这样用户能区分「文件本身没有标签」与「这个文件解析不了」，
                // 不会再误以为"已经编辑过的文件没有读取信息"。
                if (file.readError != null) {
                    MorphCard(
                        baseCorner = 20.dp,
                        pressedCorner = 10.dp,
                        containerColor = MaterialTheme.colorScheme.errorContainer,
                        modifier = Modifier.fillMaxWidth(),
                    ) { _, _ ->
                        Column(Modifier.padding(16.dp)) {
                            Text(
                                stringResource(R.string.editor_parse_failed),
                                style = MaterialTheme.typography.titleSmallEmphasized,
                                color = MaterialTheme.colorScheme.onErrorContainer,
                            )
                            Spacer(Modifier.height(4.dp))
                            Text(
                                file.readError,
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onErrorContainer,
                            )
                        }
                    }
                    Spacer(Modifier.height(12.dp))
                }

                // ============================================================
                // 封面操作区（作用于头部显示的大图）
                //   第一行：更换封面 + 分享封面
                //   第二行：移除封面（单独一行，破坏性操作用红色）
                // ============================================================
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    FilledTonalButton(
                        onClick = {
                            pickImage.launch(
                                PickVisualMediaRequest(
                                    ActivityResultContracts.PickVisualMedia.ImageOnly
                                )
                            )
                        },
                        shapes = ButtonDefaults.shapes(),
                    ) {
                        Icon(Icons.Rounded.AddPhotoAlternate, null, Modifier.size(18.dp))
                        Spacer(Modifier.width(6.dp))
                        Text(stringResource(R.string.editor_change_artwork))
                    }
                    // 有封面时才显示"分享"（弹簧缩放进出）
                    AnimatedVisibility(
                        visible = shownArtwork != null,
                        enter = scaleIn(spring()) + fadeIn(),
                        exit = scaleOut(spring()) + fadeOut(),
                    ) {
                        TextButton(
                            onClick = {
                                // 把当前封面压成 JPEG 落到缓存目录，
                                // 再经 FileProvider 转 content:// 交给系统分享面板
                                val bmp = shownArtwork ?: return@TextButton
                                runCatching {
                                    val dir = File(context.cacheDir, "share").apply { mkdirs() }
                                    File(dir, "artwork.jpg").delete()
                                    val out = File(dir, "artwork.jpg")
                                    FileOutputStream(out).use {
                                        bmp.compress(Bitmap.CompressFormat.JPEG, 92, it)
                                    }
                                    val uri = FileProvider.getUriForFile(
                                        context,
                                        "${context.packageName}.fileprovider",
                                        out,
                                    )
                                    context.startActivity(
                                        Intent.createChooser(
                                            Intent(Intent.ACTION_SEND).apply {
                                                type = "image/jpeg"
                                                putExtra(Intent.EXTRA_STREAM, uri)
                                                addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
                                            },
                                            null,
                                        )
                                    )
                                }.onFailure {
                                    Toast.makeText(
                                        context,
                                        R.string.editor_share_failed,
                                        Toast.LENGTH_SHORT,
                                    ).show()
                                }
                            },
                            shapes = ButtonDefaults.shapes(),
                        ) {
                            Icon(Icons.Rounded.Share, null, Modifier.size(18.dp))
                            Spacer(Modifier.width(4.dp))
                            Text(stringResource(R.string.editor_share_artwork))
                        }
                    }
                }

                // 移除封面：单独一行，放在上面那行按钮的下方
                AnimatedVisibility(
                    visible = shownArtwork != null,
                    enter = scaleIn(spring()) + fadeIn(),
                    exit = scaleOut(spring()) + fadeOut(),
                ) {
                    TextButton(
                        onClick = {
                            newArtwork = null
                            removeArtwork = true
                        },
                        shapes = ButtonDefaults.shapes(),
                    ) {
                        Icon(
                            Icons.Rounded.Delete, null,
                            tint = MaterialTheme.colorScheme.error,
                            modifier = Modifier.size(18.dp),
                        )
                        Spacer(Modifier.width(4.dp))
                        Text(
                            stringResource(R.string.editor_remove_artwork),
                            color = MaterialTheme.colorScheme.error,
                        )
                    }
                }

                Spacer(Modifier.height(12.dp))

                // ============================================================
                // 联网匹配入口卡片：点击【跳转独立搜索页】（参考应用
                // SearchWebTagActivity 的交互——结果几十条，整页承载）
                // ============================================================
                MorphCard(
                    baseCorner = 28.dp,
                    pressedCorner = 12.dp,
                    onClick = { onOpenOnlineSearch(searchKeyword) },
                    containerColor = MaterialTheme.colorScheme.secondaryContainer.copy(alpha = 0.5f),
                    modifier = Modifier.fillMaxWidth(),
                ) { _, _ ->
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        modifier = Modifier.padding(16.dp),
                    ) {
                        Icon(
                            Icons.Rounded.TravelExplore, null,
                            tint = MaterialTheme.colorScheme.secondary,
                            modifier = Modifier.size(28.dp),
                        )
                        Spacer(Modifier.width(12.dp))
                        Column(Modifier.weight(1f)) {
                            Text(
                                stringResource(R.string.online_match_title),
                                style = MaterialTheme.typography.titleMediumEmphasized,
                            )
                            Text(
                                when {
                                    onlineSearching -> stringResource(R.string.online_searching)
                                    onlineResults.isNotEmpty() -> stringResource(
                                        R.string.online_found, onlineResults.size,
                                    )
                                    onlineSearched -> stringResource(R.string.online_no_result)
                                    else -> stringResource(R.string.online_sources_hint)
                                },
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                        Spacer(Modifier.width(8.dp))
                        if (onlineSearching) {
                            CircularWavyProgressIndicator(Modifier.size(24.dp))
                        } else {
                            Icon(
                                Icons.Rounded.Search,
                                stringResource(R.string.online_open_search_page),
                                tint = MaterialTheme.colorScheme.primary,
                            )
                        }
                    }
                }
                // 封面下载中的提示行（从搜索页选中返回后）
                AnimatedVisibility(applyingResult, enter = fadeIn(), exit = fadeOut()) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        modifier = Modifier.padding(top = 8.dp, start = 8.dp),
                    ) {
                        CircularWavyProgressIndicator(Modifier.size(16.dp))
                        Spacer(Modifier.width(8.dp))
                        Text(
                            stringResource(R.string.online_downloading),
                            style = MaterialTheme.typography.bodySmall,
                        )
                    }
                }

                Spacer(Modifier.height(16.dp))

                // ============================================================
                // 基本信息（原"基本"分组，直接平铺）
                // ============================================================
                SectionTitle(stringResource(R.string.section_basic))
                MorphCard(
                    baseCorner = 28.dp,
                    pressedCorner = 12.dp,
                    containerColor = MaterialTheme.colorScheme.surfaceContainerLow,
                    modifier = Modifier.fillMaxWidth(),
                ) { _, _ ->
                    Column(
                        verticalArrangement = Arrangement.spacedBy(12.dp),
                        modifier = Modifier.padding(16.dp),
                    ) {
                        TagField(stringResource(R.string.field_title), tag.title) { tag = tag.copy(title = it) }
                        TagField(stringResource(R.string.field_artist), tag.artist) { tag = tag.copy(artist = it) }
                        TagField(stringResource(R.string.field_album), tag.album) { tag = tag.copy(album = it) }
                        TagField(stringResource(R.string.field_album_artist), tag.albumArtist) { tag = tag.copy(albumArtist = it) }
                    }
                }

                Spacer(Modifier.height(16.dp))

                // ============================================================
                // 详细信息（原"详细"分组，直接平铺）
                // ============================================================
                SectionTitle(stringResource(R.string.section_detail))
                MorphCard(
                    baseCorner = 28.dp,
                    pressedCorner = 12.dp,
                    containerColor = MaterialTheme.colorScheme.surfaceContainerLow,
                    modifier = Modifier.fillMaxWidth(),
                ) { _, _ ->
                    Column(
                        verticalArrangement = Arrangement.spacedBy(12.dp),
                        modifier = Modifier.padding(16.dp),
                    ) {
                        Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                            TagField(stringResource(R.string.field_year), tag.year, Modifier.weight(1f)) { tag = tag.copy(year = it) }
                            TagField(stringResource(R.string.field_track), tag.track, Modifier.weight(1f)) { tag = tag.copy(track = it) }
                        }
                        Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                            TagField(stringResource(R.string.field_disc), tag.disc, Modifier.weight(1f)) { tag = tag.copy(disc = it) }
                            TagField(stringResource(R.string.field_genre), tag.genre, Modifier.weight(1f)) { tag = tag.copy(genre = it) }
                        }
                        TagField(stringResource(R.string.field_comment), tag.comment, minLines = 2) { tag = tag.copy(comment = it) }
                        // 完整路径（只读展示，方便确认编辑的是哪个文件）
                        Text(
                            file.path,
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.outline,
                        )
                    }
                }

                Spacer(Modifier.height(16.dp))

                // ============================================================
                // 歌词（原"歌词"分组，直接平铺，多行大输入框）
                // ============================================================
                SectionTitle(stringResource(R.string.section_lyric))
                MorphCard(
                    baseCorner = 28.dp,
                    pressedCorner = 12.dp,
                    containerColor = MaterialTheme.colorScheme.surfaceContainerLow,
                    modifier = Modifier.fillMaxWidth(),
                ) { _, _ ->
                    Column(Modifier.padding(16.dp)) {
                        TagField(stringResource(R.string.field_lyrics), tag.lyrics, minLines = 8) {
                            tag = tag.copy(lyrics = it)
                        }
                    }
                }

                Spacer(Modifier.height(24.dp))
            }

            // ============================================================
            // 折叠封面头部（盖在内容上层，等价 CollapsingToolbarLayout）
            // ============================================================
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(headerHeightDp)
                    .clipToBounds() // 裁掉视差移动后超出头部的图片部分
                    .background(MaterialTheme.colorScheme.surfaceContainer),
            ) {
                // ---- 封面图层：centerCrop + 视差 ----
                // translationY = 折叠量 * 0.3：头部上移 1.0x、图相对下移 0.3x，
                // 净上移 0.7x = parallaxMultiplier 0.7（与参考 XML 一致）
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(with(density) { (statusBarPx + expandedPx).toDp() })
                        .graphicsLayer { translationY = collapseOffset * 0.3f },
                ) {
                    if (shownArtwork != null) {
                        // 封面变化时交叉淡入（换图/删图动画）
                        AnimatedContent(
                            targetState = shownArtwork,
                            transitionSpec = { fadeIn(tween(350)) togetherWith fadeOut(tween(350)) },
                            label = "headerArtwork",
                        ) { bmp ->
                            if (bmp != null) {
                                Image(
                                    bitmap = bmp.asImageBitmap(),
                                    contentDescription = stringResource(R.string.album_cover),
                                    contentScale = ContentScale.Crop, // 对应 centerCrop
                                    modifier = Modifier.fillMaxSize(),
                                )
                            }
                        }
                    } else {
                        // 无封面：主题色渐变 + 大音符（保证头部不空洞）
                        Box(
                            modifier = Modifier
                                .fillMaxSize()
                                .background(
                                    Brush.linearGradient(
                                        listOf(
                                            MaterialTheme.colorScheme.primaryContainer,
                                            MaterialTheme.colorScheme.tertiaryContainer,
                                        )
                                    )
                                ),
                            contentAlignment = Alignment.Center,
                        ) {
                            Icon(
                                Icons.Rounded.MusicNote, null,
                                tint = MaterialTheme.colorScheme.onPrimaryContainer.copy(alpha = 0.6f),
                                modifier = Modifier.size(72.dp),
                            )
                        }
                    }
                    // 底部渐变压暗：让展开态白色大标题在任意封面上都可读
                    Box(
                        modifier = Modifier
                            .fillMaxSize()
                            .background(
                                Brush.verticalGradient(
                                    0.5f to Color.Transparent,
                                    1f to Color.Black.copy(alpha = 0.45f),
                                )
                            ),
                    )
                }

                // ---- contentScrim：随折叠比例渐显的 surface 遮罩 ----
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .background(
                            MaterialTheme.colorScheme.surface.copy(alpha = fraction)
                        ),
                )

                // ---- 展开态大标题：文件名居中底部，随折叠淡出下移 ----
                Text(
                    file.fileName,
                    style = MaterialTheme.typography.titleLargeEmphasized,
                    fontWeight = FontWeight.Bold,
                    color = Color.White,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier
                        .align(Alignment.BottomCenter)
                        .padding(horizontal = 56.dp, vertical = 12.dp)
                        .graphicsLayer {
                            alpha = 1f - fraction
                            translationY = collapseOffset * 0.2f
                        },
                )

                // ---- pin 住的 Toolbar：返回键 + 折叠标题（常驻头部顶端） ----
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(top = with(density) { statusBarPx.toDp() })
                        .height(64.dp),
                ) {
                    IconButton(
                        onClick = onBack,
                        shapes = IconButtonDefaults.shapes(),
                    ) {
                        // 展开态给返回键一个半透明圆底，保证在浅色封面上可见
                        Surface(
                            shape = CircleShape,
                            color = MaterialTheme.colorScheme.surface.copy(
                                alpha = 0.55f * (1f - fraction)
                            ),
                        ) {
                            Icon(
                                Icons.AutoMirrored.Rounded.ArrowBack,
                                contentDescription = stringResource(R.string.back),
                                tint = if (fraction > 0.5f)
                                    MaterialTheme.colorScheme.onSurface
                                else Color.White,
                                modifier = Modifier.padding(8.dp),
                            )
                        }
                    }
                    // 折叠标题：居中（titleCentered），随折叠淡入
                    Text(
                        file.fileName,
                        style = MaterialTheme.typography.titleMedium,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier
                            .weight(1f)
                            .graphicsLayer { alpha = fraction },
                        textAlign = TextAlign.Center,
                    )
                    // 右侧占位（与返回键等宽，保证标题真正居中）
                    Spacer(Modifier.width(48.dp))
                }

                // ---- 头部底部分割线（对应 XML 里的 MaterialDivider 1px） ----
                HorizontalDivider(
                    modifier = Modifier.align(Alignment.BottomCenter),
                    thickness = with(density) { 1.toDp() },
                    color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = fraction),
                )
            }
        }
    }
}

// ============================================================================
// 通用形变卡片：与设置页 SettingsScreen.MorphCard 同款 —— 按下时圆角
// 在 baseCorner ↔ pressedCorner 之间弹簧过渡（28dp ↔ 12dp），松手弹回。
// 联网匹配 / 基本信息 / 详细信息 / 歌词 / 解析失败提示统一使用，
// 按压体验与设置页保持一致。
// ============================================================================

@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
private fun MorphCard(
    modifier: Modifier = Modifier,
    baseCorner: Dp = 24.dp,
    pressedCorner: Dp = 12.dp,
    onClick: () -> Unit = {},
    containerColor: androidx.compose.ui.graphics.Color = MaterialTheme.colorScheme.surfaceContainerLow,
    content: @Composable (shape: Shape, corner: Dp) -> Unit,
) {
    val interaction = remember { MutableInteractionSource() }
    val pressed by interaction.collectIsPressedAsState()
    val corner by animateDpAsState(
        targetValue = if (pressed) pressedCorner else baseCorner,
        animationSpec = spring(
            dampingRatio = 0.7f,
            stiffness = Spring.StiffnessMediumLow,
        ),
        label = "morphCardCorner",
    )
    val shape = RoundedCornerShape(corner)

    Card(
        shape = shape,
        colors = CardDefaults.cardColors(containerColor = containerColor),
        modifier = modifier.clickable(
            interactionSource = interaction,
            indication = null,
            onClick = onClick,
        ),
    ) {
        content(shape, corner)
    }
}

/** 分区小标题（基本信息/详细信息/歌词），Emphasized 排版。 */
@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
private fun SectionTitle(text: String) {
    Text(
        text,
        style = MaterialTheme.typography.titleSmallEmphasized,
        color = MaterialTheme.colorScheme.primary,
        modifier = Modifier.padding(start = 8.dp, bottom = 8.dp),
    )
}

/** 统一的标签输入框：Outlined + 大圆角，label 即字段名。 */
@Composable
private fun TagField(
    label: String,
    value: String,
    modifier: Modifier = Modifier,
    minLines: Int = 1,
    onChange: (String) -> Unit,
) {
    OutlinedTextField(
        value = value,
        onValueChange = onChange,
        label = { Text(label) },
        shape = RoundedCornerShape(16.dp),
        minLines = minLines,
        singleLine = minLines == 1,
        modifier = modifier.fillMaxWidth(),
    )
}