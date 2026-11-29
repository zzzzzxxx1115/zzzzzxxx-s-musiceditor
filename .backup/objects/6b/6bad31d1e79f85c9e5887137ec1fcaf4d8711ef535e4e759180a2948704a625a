package myzxapp2.music_editor.ui.theme

import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.MaterialExpressiveTheme
import androidx.compose.material3.MotionScheme
import androidx.compose.material3.dynamicDarkColorScheme
import androidx.compose.material3.dynamicLightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.platform.LocalContext
import myzxapp2.music_editor.data.AppSettingsStore
import myzxapp2.music_editor.data.ThemeMode

/**
 * 应用主题 —— 全面启用 Material 3 Expressive。
 *
 * 依赖 material3 1.5.0-alpha20（见 libs.versions.toml 中显式固定的版本），
 * 该版本才把 Expressive API 公开为 public：
 * - [MaterialExpressiveTheme]：表现力主题（emphasized 排版 + 形状 + 动效）；
 * - [MotionScheme.expressive]：全局弹簧动效方案，按钮形变、列表进入、
 *   页面转场自动获得更有生命力的动画；
 * - minSdk 31（Android 12），动态取色（Monet）恰好无条件可用，直接取系统壁纸色。
 *
 * 深浅色由设置里的 [ThemeMode] 决定（跟随系统 / 浅色 / 深色），
 * 选中值变化时内容会自动重组切换，无需重启。
 */
@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
fun MusicTagEditorTheme(
    // 默认值 = 设置项；用户改了设置后这里会跟着重组
    darkTheme: Boolean = when (AppSettingsStore.themeMode) {
        ThemeMode.FOLLOW_SYSTEM -> isSystemInDarkTheme()
        ThemeMode.LIGHT -> false
        ThemeMode.DARK -> true
    },
    content: @Composable () -> Unit,
) {
    val context = LocalContext.current
    // 跟随系统壁纸的动态配色，深浅色自动切换
    val colorScheme = if (darkTheme) dynamicDarkColorScheme(context) else dynamicLightColorScheme(context)

    MaterialExpressiveTheme(
        colorScheme = colorScheme,
        motionScheme = MotionScheme.expressive(),
        typography = Typography,
        content = content,
    )
}