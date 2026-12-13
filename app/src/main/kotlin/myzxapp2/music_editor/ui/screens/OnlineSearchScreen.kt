package myzxapp2.music_editor.ui.screens

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.rounded.CloudDownload
import androidx.compose.material.icons.rounded.MusicNote
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material.icons.rounded.TravelExplore
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.CircularWavyProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.FilledTonalIconButton
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.IconButtonDefaults
import androidx.compose.material3.LinearWavyProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.ripple
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import kotlinx.coroutines.flow.distinctUntilChanged
import coil3.compose.AsyncImage
import androidx.compose.ui.layout.ContentScale
import myzxapp2.music_editor.R
import myzxapp2.music_editor.data.OnlineTagSearch
import myzxapp2.music_editor.data.OnlineTagSearch.TagSource
import myzxapp2.music_editor.ui.MusicViewModel

/** 数据源显示名（文案在 strings.xml，枚举只带资源 ID）。 */
@Composable
private fun TagSource.labelRes(): String = stringResource(resId)

/** 结果徽标：把在线结果里的 source 串（含可能的 " · Album" 后缀）本地化。 */
@Composable
private fun sourceBadge(raw: String): String {
    val hit = TagSource.entries.firstOrNull {
        raw == it.label || raw.startsWith(it.label + " · ")
    } ?: return raw
    return hit.labelRes() + raw.removePrefix(hit.label)
}

/**
 * ============================================================================
 * 联网搜索页 —— 对应参考应用 SearchWebTagActivity
 * ============================================================================
 *
 * 参考应用的交互是【跳转到独立页面】做联网匹配：
 *   - 结果可能有几十条（多个版本/演唱会 Live/不同专辑），
 *     必须用整页 + LazyColumn 承载，而不是编辑页里塞一小块面板；
 *   - 顶部搜索框可随时改词重搜（键盘"搜索"键直接触发）；
 *   - 点选某条结果 -> 立即在 ViewModel 作用域下载封面+歌词（applyOnlineResult），
 *     完成后发布到 appliedResult；
 *   - 选中后自动返回编辑页，编辑页只消费已就绪的 appliedResult（不怕转场时序）。
 *
 * 进入本页时若 ViewModel 已有自动搜索结果则直接展示；
 * 没有则用传入的初始关键词自动搜一次。
 */
@OptIn(ExperimentalMaterial3Api::class, ExperimentalMaterial3ExpressiveApi::class)
@Composable
fun OnlineSearchScreen(
    viewModel: MusicViewModel,
    initialKeyword: String,
    targetPath: String,
    onBack: () -> Unit,
) {
    val searching by viewModel.onlineSearching.collectAsStateWithLifecycle()
    val results by viewModel.onlineResults.collectAsStateWithLifecycle()
    val searched by viewModel.onlineSearched.collectAsStateWithLifecycle()
    val source by viewModel.onlineSource.collectAsStateWithLifecycle()

    // 分批上屏：只渲染游标放行的前 N 条，滑到底部由 loadMoreOnlineResults 续批
    val visibleCount by viewModel.onlineVisibleCount.collectAsStateWithLifecycle()
    val hasMoreResults by viewModel.hasMoreOnlineResults.collectAsStateWithLifecycle()
    // 派生：results 的前 visibleCount 条（同源同时刻，无需额外 StateFlow）
    val visibleResults = remember(results, visibleCount) {
        if (results.size <= visibleCount) results else results.subList(0, visibleCount)
    }

    // 搜索框内容：初始用编辑页传来的猜测词
    var keyword by remember { mutableStateOf(initialKeyword) }

    // 结果列表的滚动状态：驱动"触底加载下一批"
    val listState = rememberLazyListState()

    // 换词/换源重搜后回到顶部（否则新结果从旧滚动位置中间开始显示）
    LaunchedEffect(searched, results.size, source) {
        if (results.isNotEmpty()) listState.animateScrollToItem(0)
    }

    // ---- 触底检测：最后一条已可见就放行下一批 ----
    LaunchedEffect(listState, hasMoreResults) {
        snapshotFlow {
            val info = listState.layoutInfo
            val lastVisible = info.visibleItemsInfo.lastOrNull()?.index ?: -1
            lastVisible to (info.totalItemsCount - 1)
        }.distinctUntilChanged()
            .collect { (lastVisible, lastItem) ->
                if (hasMoreResults && lastVisible >= lastItem) {
                    viewModel.loadMoreOnlineResults()
                }
            }
    }

    // 进页自动搜一次（编辑页预热过就直接复用结果，不重复请求）
    // 正在搜索时也不插手：否则会把编辑页那组"多关键词回退"任务取消掉
    LaunchedEffect(Unit) {
        if (viewModel.onlineResults.value.isEmpty() &&
            !viewModel.onlineSearching.value &&
            initialKeyword.isNotBlank()
        ) {
            viewModel.searchOnline(initialKeyword)
        }
    }

    Scaffold(
        topBar = {
            TopAppBar(
                title = {
                    Text(
                        stringResource(R.string.online_match_title),
                        style = MaterialTheme.typography.titleLargeEmphasized,
                    )
                },
                navigationIcon = {
                    IconButton(
                        onClick = onBack,
                        shapes = IconButtonDefaults.shapes(),
                    ) {
                        Icon(
                            Icons.AutoMirrored.Rounded.ArrowBack,
                            stringResource(R.string.back),
                        )
                    }
                },
                actions = {
                    Text(
                        // 顶部显示当前生效的数据源
                        source.labelRes(),
                        style = MaterialTheme.typography.labelLarge,
                        color = MaterialTheme.colorScheme.primary,
                        modifier = Modifier.padding(end = 16.dp),
                    )
                },
                colors = TopAppBarDefaults.topAppBarColors(
                    containerColor = MaterialTheme.colorScheme.surface,
                ),
            )
        },
        containerColor = MaterialTheme.colorScheme.surface,
    ) { padding ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(padding)
                .imePadding(),
        ) {
            // ---- 搜索框 + 搜索按钮 ----
            Row(
                verticalAlignment = Alignment.CenterVertically,
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 20.dp, vertical = 8.dp),
            ) {
                OutlinedTextField(
                    value = keyword,
                    onValueChange = { keyword = it },
                    label = { Text(stringResource(R.string.search_field_label)) },
                    singleLine = true,
                    shape = RoundedCornerShape(16.dp),
                    keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
                    keyboardActions = KeyboardActions(
                        onSearch = {
                            if (keyword.isNotBlank()) viewModel.searchOnline(keyword)
                        }
                    ),
                    modifier = Modifier.weight(1f),
                )
                Spacer(Modifier.width(8.dp))
                FilledTonalIconButton(
                    onClick = { viewModel.searchOnline(keyword) },
                    enabled = !searching && keyword.isNotBlank(),
                    shapes = IconButtonDefaults.shapes(),
                    modifier = Modifier.size(52.dp),
                ) {
                    if (searching) {
                        CircularWavyProgressIndicator(Modifier.size(24.dp))
                    } else {
                        Icon(Icons.Rounded.Search, stringResource(R.string.search))
                    }
                }
            }

            // ---- 数据源切换 Chip 行（参考应用搜索页顶部的"数据源"下拉） ----
            // ALL = 依次查全部源并去重；选具体源则该源优先出结果
            LazyRow(
                contentPadding = PaddingValues(horizontal = 20.dp, vertical = 4.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                items(OnlineTagSearch.TagSource.values().toList()) { s ->
                    FilterChip(
                        selected = source == s,
                        onClick = { viewModel.selectSource(s) },
                        label = { Text(s.labelRes()) },
                        enabled = !searching,
                    )
                }
            }

            // ---- 搜索中的波浪进度条 ----
            AnimatedVisibility(searching, enter = fadeIn(), exit = fadeOut()) {
                LinearWavyProgressIndicator(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 20.dp),
                )
            }

            // ---- 结果计数：已显示 / 总数（分页时能看到还剩多少） ----
            if (results.isNotEmpty()) {
                Text(
                    if (hasMoreResults) stringResource(
                        R.string.results_count_paged, visibleResults.size, results.size,
                    ) else stringResource(R.string.results_count, results.size),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.outline,
                    modifier = Modifier.padding(horizontal = 24.dp, vertical = 6.dp),
                )
            }

            // ---- 结果列表：分批上屏，滑到底部自动续下一批 ----
            LazyColumn(
                state = listState,
                contentPadding = PaddingValues(
                    start = 20.dp, end = 20.dp, top = 4.dp, bottom = 24.dp,
                ),
                verticalArrangement = Arrangement.spacedBy(8.dp),
                modifier = Modifier.fillMaxSize(),
            ) {
                itemsIndexed(visibleResults) { _, result ->
                    SearchResultCard(
                        result = result,
                        onClick = {
                            // 立即在 ViewModel 作用域启动"下载封面+歌词"流水线，
                            // 然后返回编辑页。下载与页面转场完全解耦：
                            // 转场再慢/编辑页恢复再晚，结果也已在 appliedResult 里等着。
                            viewModel.applyOnlineResult(targetPath, result)
                            onBack()
                        },
                    )
                }

                // ---- 底部：还有未上屏的结果时给一条提示行（触底即续批） ----
                if (hasMoreResults) {
                    item {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.Center,
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(vertical = 8.dp),
                        ) {
                            CircularProgressIndicator(
                                modifier = Modifier.size(14.dp),
                                strokeWidth = 2.dp,
                                color = MaterialTheme.colorScheme.primary,
                            )
                            Spacer(Modifier.width(8.dp))
                            Text(
                                stringResource(R.string.results_load_more),
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.outline,
                            )
                        }
                    }
                }

                // 空态：已搜过且没有结果
                if (searched && !searching && results.isEmpty()) {
                    item {
                        Column(
                            horizontalAlignment = Alignment.CenterHorizontally,
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(vertical = 48.dp),
                        ) {
                            Icon(
                                Icons.Rounded.TravelExplore, null,
                                tint = MaterialTheme.colorScheme.outlineVariant,
                                modifier = Modifier.size(64.dp),
                            )
                            Spacer(Modifier.height(12.dp))
                            Text(
                                stringResource(R.string.no_results),
                                style = MaterialTheme.typography.titleMedium,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                            Text(
                                stringResource(R.string.no_results_hint),
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.outline,
                            )
                        }
                    }
                }
            }
        }
    }
}

/**
 * 一条搜索结果卡片：大缩略图 + 标题 + 艺术家·专辑·年份 + 音轨信息 + 填入图标。
 * 相比编辑页内嵌的小行，这里信息更全（参考应用结果行也是多行信息）。
 */
@Composable
private fun SearchResultCard(
    result: OnlineTagSearch.OnlineResult,
    onClick: () -> Unit,
) {
    // 按压弹簧形变（与列表 MorphListCard 同参数）：baseCorner ↔ pressedCorner。
    val interaction = remember { MutableInteractionSource() }
    val pressed by interaction.collectIsPressedAsState()
    val corner by animateDpAsState(
        targetValue = if (pressed) 6.dp else 20.dp,
        animationSpec = spring(
            dampingRatio = 0.7f,
            stiffness = Spring.StiffnessMediumLow,
        ),
        label = "searchResultCardCorner",
    )
    val shape = RoundedCornerShape(corner)

    Card(
        shape = shape,
        colors = CardDefaults.cardColors(
            containerColor = MaterialTheme.colorScheme.surfaceContainerLow,
        ),
        modifier = Modifier
            .fillMaxWidth()
            .clip(shape)
            .clickable(
                interactionSource = interaction,
                indication = ripple(),
                onClick = onClick,
            ),
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            modifier = Modifier.padding(12.dp),
        ) {
            // ---- 封面缩略图（Coil 3 异步加载，共享 OkHttp 连接池） ----
            Box(
                modifier = Modifier
                    .size(56.dp)
                    .clip(RoundedCornerShape(14.dp))
                    .background(MaterialTheme.colorScheme.surfaceContainerHigh),
                contentAlignment = Alignment.Center,
            ) {
                if (result.thumbnailUrl.isNotBlank()) {
                    AsyncImage(
                        model = result.thumbnailUrl,
                        contentDescription = stringResource(R.string.cover_preview),
                        contentScale = ContentScale.Crop,
                        modifier = Modifier.fillMaxSize(),
                    )
                } else {
                    Icon(
                        Icons.Rounded.MusicNote, null,
                        tint = MaterialTheme.colorScheme.outline,
                        modifier = Modifier.size(26.dp),
                    )
                }
            }
            Spacer(Modifier.width(12.dp))
            Column(Modifier.weight(1f)) {
                Text(
                    result.title,
                    style = MaterialTheme.typography.titleSmall,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                Text(
                    result.artist,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                // 第三行：专辑 · 年份 · 音轨号（信息量对齐参考应用）
                // 分隔符与"音轨"前缀都是可视文本，走 strings.xml
                val sep = " · "
                val trackPart = if (result.trackCount > 0)
                    stringResource(R.string.track_badge_of_total, result.track, result.trackCount)
                else stringResource(R.string.track_badge, result.track)
                Text(
                    // 第三项可能为 null（track 为空时不显示音轨），显式声明成
                    // List<String?>，先 filterNotNull 再过滤空串，避免可空调用。
                    listOf<String?>(
                        result.album,
                        result.year,
                        result.track.takeIf { it.isNotBlank() }?.let { trackPart },
                    ).filterNotNull().filter { it.isNotBlank() }.joinToString(sep),
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.outline,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
            Spacer(Modifier.width(8.dp))
            Column(horizontalAlignment = Alignment.End) {
                // 数据源徽标：多源合并时能一眼区分来自网易云/QQ/iTunes/MusicBrainz
                Surface(
                    shape = RoundedCornerShape(8.dp),
                    color = MaterialTheme.colorScheme.secondaryContainer,
                ) {
                    Text(
                        sourceBadge(result.source),
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSecondaryContainer,
                        modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp),
                    )
                }
                Spacer(Modifier.height(6.dp))
                // "填入"动作图标：标签+封面一起拿下来
                Icon(
                    Icons.Rounded.CloudDownload,
                    contentDescription = stringResource(R.string.fill_this_result),
                    tint = MaterialTheme.colorScheme.primary,
                    modifier = Modifier.size(22.dp),
                )
            }
        }
    }
}