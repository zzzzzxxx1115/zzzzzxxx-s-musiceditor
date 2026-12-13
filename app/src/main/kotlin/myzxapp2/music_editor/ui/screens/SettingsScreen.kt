package myzxapp2.music_editor.ui.screens

import android.content.Context
import android.content.Intent
import android.net.Uri
import android.widget.ImageView
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.spring
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.rounded.Code
import androidx.compose.material.icons.rounded.Download
import androidx.compose.material.icons.rounded.WarningAmber
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.IconButtonDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Slider
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.viewinterop.AndroidView
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.zIndex
import myzxapp2.music_editor.R
import myzxapp2.music_editor.data.AppSettingsStore
import myzxapp2.music_editor.data.ScrimMode
import myzxapp2.music_editor.data.ThemeMode
import myzxapp2.music_editor.data.UpdateChecker
import kotlin.math.roundToInt
import kotlinx.coroutines.launch

/** 关于页的"源代码"跳转地址。 */
private const val GITHUB_URL =
    "https://github.com/zzzzzxxx1115/zzzzzxxx-s-musiceditor"

/** 设置项文案的中文名（不再硬编码，全部指回 strings.xml）。 */
@Composable
private fun ThemeMode.labelRes(): String = stringResource(
    when (this) {
        ThemeMode.FOLLOW_SYSTEM -> R.string.theme_follow_system
        ThemeMode.LIGHT -> R.string.theme_light
        ThemeMode.DARK -> R.string.theme_dark
    },
)

/** 遮罩方案的名称与说明。 */
@Composable
private fun ScrimMode.labelRes(): String = stringResource(
    when (this) {
        ScrimMode.TRANSLUCENT -> R.string.scrim_translucent
        ScrimMode.BLUR -> R.string.scrim_blur
        ScrimMode.NONE -> R.string.scrim_none
    },
)

@Composable
private fun ScrimMode.subtitleRes(): String = stringResource(
    when (this) {
        ScrimMode.TRANSLUCENT -> R.string.scrim_translucent_sub
        ScrimMode.BLUR -> R.string.scrim_blur_sub
        ScrimMode.NONE -> R.string.scrim_none_sub
    },
)

/**
 * 设置页 —— 外观 / 目录列表 / 关于。
 *
 * 卡片形变策略：
 *   - 外观组、目录列表组、关于卡片：全部使用 [MorphCard]，按下时圆角
 *     在 baseCorner ↔ pressedCorner 之间弹簧过渡；关于卡片 28dp ↔ 12dp，
 *     其余卡片 24dp ↔ 12dp；
 *   - 关于卡片的内部渐变 Banner 只跟随外壳【上方两角】变形，
 *     下方两角保持直角（用 MorphCard 回传的实时 corner 单独裁）。
 *
 * 关于卡片纵向顺序：
 *   Banner → 13 → 头像 → 12 → 应用名称 → 2 → 当前版本 → 1 → 作者
 *   → 20 → 分割线 → 8 → 最新版本 → 8 → 分割线 → 底部按钮区
 */
@OptIn(ExperimentalMaterial3Api::class, ExperimentalMaterial3ExpressiveApi::class)
@Composable
fun SettingsScreen(onBack: () -> Unit) {
    val density = LocalDensity.current
    val context = LocalContext.current
    val hairline = with(density) { 1.toDp() }
    var topBarHeightPx by remember { mutableIntStateOf(0) }
    val topBarHeight = with(density) { topBarHeightPx.toDp() }

    // ---- 版本更新检查状态 ----
    val localVersion = remember { UpdateChecker.currentVersion(context) }
    val scope = rememberCoroutineScope()
    var updateState by remember { mutableStateOf<UpdateUiState>(UpdateUiState.Idle) }
    val fetchUpdate: () -> Unit = {
        if (updateState !is UpdateUiState.Loading) {
            updateState = UpdateUiState.Loading
            scope.launch {
                updateState = UpdateChecker.fetchLatest()
                    .fold(
                        onSuccess = { UpdateUiState.Success(it) },
                        onFailure = { UpdateUiState.Failed(it.message ?: "error") },
                    )
            }
        }
    }

    // 进入设置页自动查一次最新 release
    LaunchedEffect(Unit) { fetchUpdate() }

    // 点击更新区块 → 跳浏览器看 Releases 页（有具体 release 就直达那条）
    val openReleases: () -> Unit = {
        val url = (updateState as? UpdateUiState.Success)?.release?.pageUrl
            ?.takeIf { it.startsWith("http://") || it.startsWith("https://") }
            ?: UpdateChecker.RELEASES_PAGE
        runCatching {
            context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(url)))
        }
    }

    Scaffold(
        modifier = Modifier.fillMaxSize(),
        contentWindowInsets = WindowInsets(0, 0, 0, 0),
        topBar = {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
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
                // inner Column = content padding only;
                // divider outside padding -> full width.
                Column(Modifier.padding(start = 16.dp, top = 16.dp, end = 16.dp)) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 4.dp, vertical = 4.dp),
                ) {
                    IconButton(
                        onClick = onBack,
                        shapes = IconButtonDefaults.shapes(),
                    ) {
                        Icon(
                            Icons.AutoMirrored.Rounded.ArrowBack,
                            contentDescription = stringResource(R.string.back),
                        )
                    }
                    Text(
                        stringResource(R.string.settings_title),
                        style = MaterialTheme.typography.titleLargeEmphasized,
                        fontWeight = FontWeight.Bold,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.weight(1f),
                    )
                }
                }
                // divider outside padding -> full width;
                // 4dp gap above via Spacer.
                Spacer(Modifier.height(4.dp))
                HorizontalDivider(
                    thickness = hairline,
                    color = MaterialTheme.colorScheme.outlineVariant,
                )
            }
        },
    ) { _ ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .verticalScroll(rememberScrollState())
                .padding(top = topBarHeight)
                .padding(horizontal = 16.dp)
                .navigationBarsPadding(),
        ) {
            Spacer(Modifier.height(12.dp))

            // ============================================================
            // 1. 外观
            // ============================================================
            SettingsGroup(title = stringResource(R.string.settings_group_appearance)) {
                SettingsLabel(stringResource(R.string.settings_theme_mode))
                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    ThemeMode.entries.forEach { mode ->
                        FilterChip(
                            selected = AppSettingsStore.themeMode == mode,
                            onClick = { AppSettingsStore.applyThemeMode(mode) },
                            label = {
                                Text(
                                    mode.labelRes(),
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                )
                            },
                        )
                    }
                }

                Spacer(Modifier.height(14.dp))
                SettingsLabel(stringResource(R.string.settings_scrim_mode))
                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    ScrimMode.entries.forEach { mode ->
                        FilterChip(
                            selected = AppSettingsStore.loadingScrimMode == mode,
                            onClick = { AppSettingsStore.applyLoadingScrimMode(mode) },
                            label = {
                                Text(
                                    mode.labelRes(),
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                )
                            },
                        )
                    }
                }
                Text(
                    AppSettingsStore.loadingScrimMode.subtitleRes(),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(top = 6.dp),
                )

                Spacer(Modifier.height(8.dp))
                SwitchRow(
                    title = stringResource(R.string.set_translucent_topbar),
                    subtitle = stringResource(R.string.set_translucent_topbar_sub),
                    checked = AppSettingsStore.translucentTopBar,
                    onCheckedChange = { AppSettingsStore.applyTranslucentTopBar(it) },
                )
                SwitchRow(
                    title = stringResource(R.string.set_album_mode),
                    subtitle = stringResource(R.string.set_album_mode_sub),
                    checked = AppSettingsStore.albumMode,
                    onCheckedChange = { AppSettingsStore.applyAlbumMode(it) },
                )
                if (AppSettingsStore.albumMode) {
                    // 专辑列数：2..4 三档离散滑动条（steps=1 → 中间一个吸附点 = 3）。
                    val columnsText = stringResource(R.string.set_album_columns)
                    val valueText = stringResource(
                        R.string.set_album_columns_value, AppSettingsStore.albumColumns,
                    )
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(top = 6.dp),
                    ) {
                        Text(
                            columnsText,
                            style = MaterialTheme.typography.bodyLarge,
                            modifier = Modifier.weight(1f),
                        )
                        Text(
                            valueText,
                            style = MaterialTheme.typography.labelLarge,
                            color = MaterialTheme.colorScheme.primary,
                        )
                    }
                    Slider(
                        value = AppSettingsStore.albumColumns.toFloat(),
                        onValueChange = {
                            AppSettingsStore.applyAlbumColumns(it.roundToInt().coerceIn(2, 4))
                        },
                        valueRange = 2f..4f,
                        steps = 1,
                    )
                }
            }

            // ============================================================
            // 2. 目录列表
            // ============================================================
            SettingsGroup(title = stringResource(R.string.settings_group_list)) {
                SwitchRow(
                    title = stringResource(R.string.set_show_hidden),
                    subtitle = stringResource(R.string.set_show_hidden_sub),
                    checked = AppSettingsStore.showHiddenFiles,
                    onCheckedChange = { AppSettingsStore.applyShowHiddenFiles(it) },
                )
                SwitchRow(
                    title = stringResource(R.string.set_show_duration),
                    subtitle = stringResource(R.string.set_show_duration_sub),
                    checked = AppSettingsStore.showDuration,
                    onCheckedChange = { AppSettingsStore.applyShowDuration(it) },
                )
                SwitchRow(
                    title = stringResource(R.string.set_show_artwork),
                    subtitle = stringResource(R.string.set_show_artwork_sub),
                    checked = AppSettingsStore.showArtwork,
                    onCheckedChange = { AppSettingsStore.applyShowArtwork(it) },
                )
                SwitchRow(
                    title = stringResource(R.string.set_load_artwork),
                    subtitle = stringResource(R.string.set_load_artwork_sub),
                    checked = AppSettingsStore.loadArtwork,
                    onCheckedChange = { AppSettingsStore.applyLoadArtwork(it) },
                )
                SwitchRow(
                    title = stringResource(R.string.set_load_all),
                    subtitle = stringResource(R.string.set_load_all_sub),
                    checked = AppSettingsStore.loadAllAtOnce,
                    onCheckedChange = { AppSettingsStore.applyLoadAllAtOnce(it) },
                )
            }

            // ============================================================
            // 3. 关于 —— 外壳按压形变（28dp ↔ 12dp）
            //    渐变 Banner 只跟随外壳【上方两角】变形，下方两角保持直角。
            //    纵向顺序：Banner → 13 → 头像 → 12 → 应用名称 → 2 → 当前版本
            //             → 1 → 作者 → 20 → 分割线 → 8 → 最新版本
            //             → 8 → 分割线 → 底部按钮区
            // ============================================================
            Text(
                stringResource(R.string.settings_group_about),
                style = MaterialTheme.typography.titleSmallEmphasized,
                color = MaterialTheme.colorScheme.primary,
                modifier = Modifier.padding(start = 8.dp, top = 4.dp, bottom = 8.dp),
            )
            MorphCard(
                baseCorner = 28.dp,
                pressedCorner = 12.dp,
                containerColor = MaterialTheme.colorScheme.surfaceContainerLow,
                modifier = Modifier.fillMaxWidth(),
            ) { _, corner ->
                Column(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalAlignment = Alignment.CenterHorizontally,
                ) {
                    // ---- 1. 顶部渐变 Banner（只裁上方两角，跟随外壳实时圆角） ----
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(96.dp)
                            .clip(
                                RoundedCornerShape(
                                    topStart = corner,
                                    topEnd = corner,
                                )
                            )
                            .background(
                                Brush.verticalGradient(
                                    listOf(
                                        MaterialTheme.colorScheme.primaryContainer,
                                        MaterialTheme.colorScheme.tertiaryContainer,
                                    )
                                )
                            ),
                    )

                    // ---- 间距 13 ----
                    Spacer(Modifier.height(13.dp))

                    // ---- 2. 圆形头像（ImageView 方案，AndroidView 自身裁圆） ----
                    Box(
                        modifier = Modifier
                            .size(72.dp)
                            .background(
                                MaterialTheme.colorScheme.primaryContainer,
                                CircleShape,
                            ),
                        contentAlignment = Alignment.Center,
                    ) {
                        AndroidView(
                            factory = { ctx ->
                                ImageView(ctx).apply {
                                    setImageResource(R.mipmap.ic_launcher)
                                    scaleType = ImageView.ScaleType.CENTER_CROP
                                }
                            },
                            modifier = Modifier
                                .size(56.dp)
                                .clip(CircleShape),
                        )
                    }

                    // ---- 间距 12 ----
                    Spacer(Modifier.height(12.dp))

                    // ---- 3. 应用名称 ----
                    Text(
                        stringResource(R.string.app_name),
                        style = MaterialTheme.typography.headlineSmallEmphasized,
                        fontWeight = FontWeight.Bold,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.padding(horizontal = 24.dp),
                    )

                    // ---- 间距 2 ----
                    Spacer(Modifier.height(2.dp))

                    // ---- 4. 当前版本 ----
                    Text(
                        stringResource(R.string.about_current_version, localVersion),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )

                    // ---- 5. 作者（顶部间距 1） ----
                    Spacer(Modifier.height(1.dp))
                    Text(
                        stringResource(R.string.about_author),
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        textAlign = TextAlign.Center,
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 24.dp),
                    )

                    // ---- 6. 分割线（作者与最新版本之间） ----
                    Spacer(Modifier.height(20.dp))
                    HorizontalDivider(
                        thickness = hairline,
                        color = MaterialTheme.colorScheme.outlineVariant,
                    )
                    Spacer(Modifier.height(8.dp))

                    // ---- 7. 最新版本（纵向排布） ----
                    UpdateCheckRow(
                        state = updateState,
                        localVersion = localVersion,
                        onClick = openReleases,
                    )

                    // ---- 8. 分割线（最新版本与底部按钮之间） ----
                    Spacer(Modifier.height(10.dp))
                    HorizontalDivider(
                        thickness = hairline,
                        color = MaterialTheme.colorScheme.outlineVariant,
                    )

                    // ---- 9. 底部按钮区 ----
                    Row(
                        horizontalArrangement = Arrangement.spacedBy(12.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 16.dp, vertical = 12.dp),
                    ) {
                        FilledTonalButton(
                            onClick = {
                                context.startActivity(
                                    Intent(Intent.ACTION_VIEW, Uri.parse(GITHUB_URL))
                                )
                            },
                            shapes = ButtonDefaults.shapes(),
                            modifier = Modifier.weight(1f),
                        ) {
                            Icon(Icons.Rounded.Code, null, Modifier.size(18.dp))
                            Spacer(Modifier.width(6.dp))
                            Text(
                                stringResource(R.string.about_source_code),
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                        }
                        TextButton(
                            onClick = {
                                val crash: String? = null
                                crash!!.length
                            },
                            shapes = ButtonDefaults.shapes(),
                            modifier = Modifier.weight(1f),
                        ) {
                            Text(
                                stringResource(R.string.test_crash_button),
                                color = MaterialTheme.colorScheme.error,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                        }
                    }
                }
            }
            Spacer(Modifier.height(32.dp))
        }
    }
}

// ============================================================================
// 版本更新检查：状态 + 关于卡片里的展示块（纵向排布）
// ============================================================================

/** 检查更新的界面状态。 */
private sealed interface UpdateUiState {
    data object Idle : UpdateUiState
    data object Loading : UpdateUiState
    data class Success(val release: UpdateChecker.LatestRelease) : UpdateUiState
    data class Failed(val reason: String) : UpdateUiState
}

/**
 * 关于卡片中的“最新版本”区块（纵向排布）。
 * 进入设置页时自动请求一次，展示 检查中 / 成功（已最新或有新版）/ 失败 三态；
 * 整块可点，点击一律跳系统浏览器打开 GitHub Releases 页。
 *
 * 注意：UpdateChecker.LatestRelease 不再携带 APK 直链，
 * 所以“下载”按钮与整块点击都走 release 页面。
 */
@OptIn(ExperimentalMaterial3Api::class, ExperimentalMaterial3ExpressiveApi::class)
@Composable
private fun UpdateCheckRow(
    state: UpdateUiState,
    localVersion: String,
    onClick: () -> Unit,
) {
    val context = LocalContext.current
    val latest = (state as? UpdateUiState.Success)?.release

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(16.dp))
            .clickable(onClick = onClick)
            .padding(horizontal = 24.dp, vertical = 6.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(4.dp),
    ) {
        // ---- 状态块（纵向） ----
        when (state) {
            UpdateUiState.Idle, UpdateUiState.Loading -> {
                CircularProgressIndicator(
                    modifier = Modifier.size(13.dp),
                    strokeWidth = 2.dp,
                    color = MaterialTheme.colorScheme.primary,
                )
                Text(
                    stringResource(R.string.update_checking),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }

            is UpdateUiState.Failed -> {
                Icon(
                    Icons.Rounded.WarningAmber,
                    null,
                    Modifier.size(15.dp),
                    tint = MaterialTheme.colorScheme.error,
                )
                Text(
                    stringResource(R.string.update_failed, state.reason),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.error,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                    textAlign = TextAlign.Center,
                )
            }

            is UpdateUiState.Success -> {
                Text(
                    stringResource(R.string.update_latest_label),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                Text(
                    state.release.tag,
                    style = MaterialTheme.typography.bodySmall,
                    fontWeight = FontWeight.SemiBold,
                    color = MaterialTheme.colorScheme.onSurface,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        }

        // ---- 发布日期 / 是否可更新 ----
        if (latest != null) {
            val isNewer = UpdateChecker.isNewer(latest.tag, localVersion)
            Text(
                if (isNewer) {
                    stringResource(R.string.update_available, latest.publishedDate)
                } else {
                    stringResource(R.string.update_up_to_date)
                },
                style = MaterialTheme.typography.bodySmall,
                color = if (isNewer) MaterialTheme.colorScheme.primary
                else MaterialTheme.colorScheme.onSurfaceVariant,
                textAlign = TextAlign.Center,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
            )

            // ---- 有新版才给“下载/查看”按钮 ----
            // LatestRelease 不再带 apkUrl，点击统一跳 release 页面。
            if (isNewer) {
                Spacer(Modifier.height(6.dp))
                FilledTonalButton(
                    onClick = {
                        val url = latest.pageUrl
                            .takeIf { it.startsWith("http://") || it.startsWith("https://") }
                            ?: UpdateChecker.RELEASES_PAGE
                        runCatching {
                            context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(url)))
                        }
                    },
                    shapes = ButtonDefaults.shapes(),
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Icon(Icons.Rounded.Download, null, Modifier.size(18.dp))
                    Spacer(Modifier.width(6.dp))
                    Text(
                        stringResource(R.string.update_download),
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
            }
        }
    }
}

// ============================================================================
// 通用形变卡片：外观组 / 目录列表组 / 关于卡片统一使用
// ============================================================================

@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
private fun MorphCard(
    modifier: Modifier = Modifier,
    baseCorner: Dp = 24.dp,
    pressedCorner: Dp = 12.dp,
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
            onClick = {},
        ),
    ) {
        content(shape, corner)
    }
}

@Composable
private fun SettingsGroup(
    title: String,
    content: @Composable () -> Unit,
) {
    Text(
        title,
        style = MaterialTheme.typography.titleSmallEmphasized,
        color = MaterialTheme.colorScheme.primary,
        modifier = Modifier.padding(start = 8.dp, top = 4.dp, bottom = 8.dp),
    )
    MorphCard(baseCorner = 24.dp) { _, _ ->
        Column(modifier = Modifier.padding(16.dp)) { content() }
    }
    Spacer(Modifier.height(16.dp))
}

/**
 * 一行「左侧标签（弱化色）— 右侧值（主色，右对齐）」。
 * 用于关于卡片里的「标签 — 值」信息行。
 */
@Composable
private fun InfoRow(
    label: String,
    value: String,
) {
    Row(
        verticalAlignment = Alignment.CenterVertically,
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 24.dp, vertical = 10.dp),
    ) {
        Text(
            label,
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        Spacer(Modifier.width(12.dp))
        Text(
            value,
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurface,
            textAlign = TextAlign.End,
            modifier = Modifier.weight(1f),
        )
    }
}

@Composable
private fun SettingsLabel(text: String) {
    Text(
        text,
        style = MaterialTheme.typography.bodyMedium,
        fontWeight = FontWeight.Medium,
        modifier = Modifier.padding(bottom = 6.dp),
    )
}

@Composable
private fun SwitchRow(
    title: String,
    subtitle: String,
    checked: Boolean,
    onCheckedChange: (Boolean) -> Unit,
) {
    Row(
        verticalAlignment = Alignment.CenterVertically,
        modifier = Modifier
            .fillMaxWidth()
            .padding(vertical = 6.dp),
    ) {
        Column(Modifier.weight(1f)) {
            Text(
                title,
                style = MaterialTheme.typography.bodyLarge,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            Text(
                subtitle,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
            )
        }
        Spacer(Modifier.width(12.dp))
        Switch(checked = checked, onCheckedChange = onCheckedChange)
    }
}

@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
private fun SettingsValueRow(
    title: String,
    value: String,
    enabled: Boolean,
    onClick: () -> Unit,
) {
    Row(
        verticalAlignment = Alignment.CenterVertically,
        modifier = Modifier
            .fillMaxWidth()
            .padding(vertical = 6.dp),
    ) {
        Text(
            title,
            style = MaterialTheme.typography.bodyLarge,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.weight(1f),
        )
        Spacer(Modifier.width(12.dp))
        if (enabled) {
            TextButton(
                onClick = onClick,
                shapes = ButtonDefaults.shapes(),
            ) {
                Text(
                    value,
                    style = MaterialTheme.typography.bodySmall,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        } else {
            Text(
                value,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.outline,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.widthIn(max = 200.dp),
            )
        }
    }
}