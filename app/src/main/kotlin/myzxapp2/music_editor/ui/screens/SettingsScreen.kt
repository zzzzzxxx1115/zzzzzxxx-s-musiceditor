package myzxapp2.music_editor.ui.screens

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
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
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import myzxapp2.music_editor.data.AppSettingsStore
import myzxapp2.music_editor.data.ScrimMode
import myzxapp2.music_editor.data.ThemeMode

/**
 * ============================================================================
 * 设置页 —— 复刻参考应用「音乐标签」SettingsActivity 里与"标签编辑体验"相关
 * 的设置项（跳过主题色 / 音乐源这类本项目不需要的条目）。
 * ============================================================================
 *
 * 分组结构：
 *   1. 外观      —— 深色主题模式
 *   2. 目录列表  —— 显示隐藏文件 / 显示时长 / 显示封面
 *   3. 关于      —— 版本与说明
 * （「在线搜索」「歌词」分组按用户要求移除：iTunes 地区固定 auto，
 *   歌词目录不再提供选择，统一走全局默认目录。）
 *
 * 所有设置都通过 [AppSettingsStore] 读写：改完立即生效，无需重启，
 * 也不需要"确定"按钮。
 *
 * @param onBack 返回列表页
 */
@OptIn(ExperimentalMaterial3Api::class, ExperimentalMaterial3ExpressiveApi::class)
@Composable
fun SettingsScreen(onBack: () -> Unit) {
    val density = LocalDensity.current
    // 1px 分割线（物理像素换算成 dp）
    val hairline = with(density) { 1.toDp() }

    Scaffold(
        modifier = Modifier.fillMaxSize(),
        // 顶栏自己处理状态栏 insets
        contentWindowInsets = WindowInsets(0, 0, 0, 0),
        topBar = {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .background(MaterialTheme.colorScheme.surfaceContainer)
                    .statusBarsPadding()
                    // 与文件列表顶栏完全一致：状态栏下方再留 16dp
                    .padding(top = 16.dp),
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
                            contentDescription = "返回",
                        )
                    }
                    Text(
                        "设置",
                        style = MaterialTheme.typography.titleLargeEmphasized,
                        fontWeight = FontWeight.Bold,
                        modifier = Modifier.weight(1f),
                    )
                }
                // 与列表页一致：分割线上方留 2dp
                HorizontalDivider(
                    modifier = Modifier.padding(top = 2.dp),
                    thickness = hairline,
                    color = MaterialTheme.colorScheme.outlineVariant,
                )
            }
        },
    ) { padding ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(padding)
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 16.dp),
        ) {
            Spacer(Modifier.height(12.dp))

            // ============================================================
            // 1. 外观
            // ============================================================
            SettingsGroup(title = "外观") {
                SettingsLabel("深色主题")
                // 三选一：跟随系统 / 浅色 / 深色（对应参考应用 dark_theme）
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    ThemeMode.entries.forEach { mode ->
                        FilterChip(
                            selected = AppSettingsStore.themeMode == mode,
                            onClick = { AppSettingsStore.applyThemeMode(mode) },
                            label = { Text(mode.label) },
                        )
                    }
                }

                Spacer(Modifier.height(14.dp))
                SettingsLabel("加载遮罩")
                // 三选一：半透明纱幕 / RenderEffect 高斯模糊 / 不遮罩
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    ScrimMode.entries.forEach { mode ->
                        FilterChip(
                            selected = AppSettingsStore.loadingScrimMode == mode,
                            onClick = { AppSettingsStore.applyLoadingScrimMode(mode) },
                            label = { Text(mode.label) },
                        )
                    }
                }
                // 说明当前选中的方案（含性能提示）
                Text(
                    AppSettingsStore.loadingScrimMode.subtitle,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(top = 6.dp),
                )
            }

            // ============================================================
            // 2. 目录列表
            // ============================================================
            SettingsGroup(title = "目录列表") {
                SwitchRow(
                    title = "显示隐藏文件",
                    subtitle = "以「.」开头的文件和目录也一并列出",
                    checked = AppSettingsStore.showHiddenFiles,
                    onCheckedChange = { AppSettingsStore.applyShowHiddenFiles(it) },
                )
                SwitchRow(
                    title = "显示时长",
                    subtitle = "音乐行右侧显示 m:ss 时长胶囊",
                    checked = AppSettingsStore.showDuration,
                    onCheckedChange = { AppSettingsStore.applyShowDuration(it) },
                )
                SwitchRow(
                    title = "显示封面",
                    subtitle = "读取到内嵌封面时在列表中显示缩略图",
                    checked = AppSettingsStore.showArtwork,
                    onCheckedChange = { AppSettingsStore.applyShowArtwork(it) },
                )
                SwitchRow(
                    title = "加载内嵌封面",
                    subtitle = "关闭后列表解析时完全不解码封面，大目录明显更快（编辑页仍会读取当前这首）",
                    checked = AppSettingsStore.loadArtwork,
                    onCheckedChange = { AppSettingsStore.applyLoadArtwork(it) },
                )
            }

            // ============================================================
            // 3. 关于
            // ============================================================
            SettingsGroup(title = "关于") {
                SettingsValueRow(
                    title = "版本",
                    value = "1.0",
                    enabled = false,
                    onClick = {},
                )
                Text(
                    "朕的音乐 · zzzzzxxx&qwen4max\n" +
                        "支持 MP3 / FLAC / M4A / OGG / OPUS / WAV / WMA / APE 格式",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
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
            Text(title, style = MaterialTheme.typography.bodyLarge)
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
        Text(title, style = MaterialTheme.typography.bodyLarge, modifier = Modifier.weight(1f))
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
            )
        }
    }
}