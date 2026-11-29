package myzxapp2.music_editor.ui.screens

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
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
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.zIndex
import myzxapp2.music_editor.R
import myzxapp2.music_editor.data.AppSettingsStore
import myzxapp2.music_editor.data.ScrimMode
import myzxapp2.music_editor.data.ThemeMode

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
 * ============================================================================
 * 设置页 —— 复刻参考应用「音乐标签」SettingsActivity 里与"标签编辑体验"相关
 * 的设置项（跳过主题色 / 音乐源这类本项目不需要的条目）。
 * ============================================================================
 *
 * 分组结构：
 *   1. 外观      —— 深色主题模式
 *   2. 目录列表  —— 显示隐藏文件 / 显示时长 / 显示封面
 *   3. 关于      —— 版本与说明 + 测试用报错按钮
 *
 * 所有设置都通过 [AppSettingsStore] 读写：改完立即生效，无需重启，
 * 也不需要"确定"按钮。
 *
 * 大字号适配：所有可能变长的 Text 均加 maxLines/overflow；
 * chip 组使用 FlowRow 自动换行，避免 fontScale 较大时溢出。
 *
 * @param onBack 返回列表页
 */
@OptIn(ExperimentalMaterial3Api::class, ExperimentalMaterial3ExpressiveApi::class)
@Composable
fun SettingsScreen(onBack: () -> Unit) {
    val density = LocalDensity.current
    // 1px 分割线（物理像素换算成 dp）
    val hairline = with(density) { 1.toDp() }
    // 顶栏实测高度（px，含状态栏）——用于给滚动内容加顶部留白
    var topBarHeightPx by remember { mutableIntStateOf(0) }
    val topBarHeight = with(density) { topBarHeightPx.toDp() }

    Scaffold(
        modifier = Modifier.fillMaxSize(),
        // 顶栏自己处理状态栏 insets
        contentWindowInsets = WindowInsets(0, 0, 0, 0),
        topBar = {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    // 内容区铺满整屏（滚动时会经过顶栏底下），zIndex 保证顶栏在上层
                    .zIndex(1f)
                    .onSizeChanged { topBarHeightPx = it.height }
                    // 半透明顶栏：滚动内容隔着这层纱透出来
                    .background(
                        MaterialTheme.colorScheme.surfaceContainer.copy(alpha = 0.82f)
                    )
                    .statusBarsPadding()
                    // 与文件列表顶栏完全一致：状态栏下方再留 16dp
                    .padding(start = 16.dp, top = 16.dp, end = 16.dp),
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 4.dp, vertical = 4.dp),
                ) {
                    IconButton(onClick = onBack) {
                        Icon(
                            Icons.AutoMirrored.Rounded.ArrowBack,
                            contentDescription = stringResource(R.string.back),
                        )
                    }
                    Text(
                        stringResource(R.string.settings_title),
                        style = MaterialTheme.typography.titleLargeEmphasized,
                        fontWeight = FontWeight.Bold,
                        // 大字号/长标题：单行省略，避免顶栏被撑高
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.weight(1f),
                    )
                }
                // 与列表页一致：分割线上方留 4dp
                HorizontalDivider(
                    modifier = Modifier.padding(top = 4.dp),
                    thickness = hairline,
                    color = MaterialTheme.colorScheme.outlineVariant,
                )
            }
        },
    ) { _ ->
        // 【半透明顶栏】不吃 Scaffold 的顶部 padding，让内容铺满整屏；
        // 顶栏高度作为「滚动内容内部」的首部留白（必须排在 verticalScroll 之后，
        // 才是在视口内留白 —— 静止时首组卡片位于顶栏下方，继续上滑时
        // 条目会滚到半透明顶栏底下透出来）。
        Column(
            modifier = Modifier
                .fillMaxSize()
                .verticalScroll(rememberScrollState())
                .padding(top = topBarHeight)
                .padding(horizontal = 16.dp)
                // 底部避开手势导航栏
                .navigationBarsPadding(),
        ) {
            Spacer(Modifier.height(12.dp))

            // ============================================================
            // 1. 外观
            // ============================================================
            SettingsGroup(title = stringResource(R.string.settings_group_appearance)) {
                SettingsLabel(stringResource(R.string.settings_theme_mode))
                // 三选一：跟随系统 / 浅色 / 深色（对应参考应用 dark_theme）
                // 使用 FlowRow：大字号/窄屏时自动换行，不再溢出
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
                // 三选一：半透明纱幕 / RenderEffect 高斯模糊 / 不遮罩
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
                // 说明当前选中的方案（含性能提示）
                Text(
                    AppSettingsStore.loadingScrimMode.subtitleRes(),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(top = 6.dp),
                )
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
            // 3. 关于
            // ============================================================
            SettingsGroup(title = stringResource(R.string.settings_group_about)) {
                SettingsValueRow(
                    title = stringResource(R.string.about_version),
                    value = stringResource(R.string.about_version_value),
                    enabled = false,
                    onClick = {},
                )
                Text(
                    stringResource(R.string.about_footer),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )

                // ===== 测试用：触发空指针，验证全局异常捕捉 =====
                Spacer(Modifier.height(12.dp))
                FilledTonalButton(
                    onClick = {
                        // 最简单方案：对 null 强制解包，抛 NullPointerException
                        val crash: String? = null
                        crash!!.length
                    },
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Text(stringResource(R.string.test_crash_button))
                }
            }

            Spacer(Modifier.height(32.dp))
        }
    }
}

/** 一个设置分组：小标题 + 圆角卡片容器。 */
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
    Card(
        shape = RoundedCornerShape(24.dp),
        colors = CardDefaults.cardColors(
            containerColor = MaterialTheme.colorScheme.surfaceContainerLow,
        ),
        modifier = Modifier.fillMaxWidth(),
    ) {
        Column(modifier = Modifier.padding(16.dp)) { content() }
    }
    Spacer(Modifier.height(16.dp))
}

/** 分组内的字段名小标题。 */
@Composable
private fun SettingsLabel(text: String) {
    Text(
        text,
        style = MaterialTheme.typography.bodyMedium,
        fontWeight = FontWeight.Medium,
        modifier = Modifier.padding(bottom = 6.dp),
    )
}

/** 带开关的设置行：标题 + 说明 + Switch。 */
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
                // 大字号下标题单行省略，避免整行过高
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

/** 带当前值的设置行（点击可编辑 / 跳转）。 */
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
            TextButton(onClick = onClick) {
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
                // 大字号下限制右侧宽度，防止把左侧标题挤没
                modifier = Modifier.widthIn(max = 200.dp),
            )
        }
    }
}