package myzxapp2.music_editor

import android.content.Intent
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.displayCutoutPadding
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.rounded.Share
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.IconButtonDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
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
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.zIndex
import myzxapp2.music_editor.ui.theme.MusicTagEditorTheme
import myzxapp2.music_editor.util.CrashHandler
import java.io.File

/**
 * ============================================================================
 * 崩溃报告页 —— 展示 [CrashHandler] 收集到的堆栈
 * ============================================================================
 *
 * 视觉与交互对齐 SettingsScreen / MusicListScreen：
 *   - 半透明顶栏（surfaceContainer α=0.82）+ 1px 发丝分割线；
 *   - 顶栏高度 onSizeChanged 实测，正文可滚到顶栏底下透出；
 *   - 标题单行省略，大字号 / 窄屏不撑破；
 *   - 正文卡片走主题色，等宽字体、可选中复制；
 *   - 「分享」按钮移到顶栏右上角（图标按钮），底部不再有操作区。
 *
 * 【独立进程 :crash】见 Manifest 的 android:process。崩溃时本进程主线程已经
 * 抛异常、随后会被 killProcess，只有跑在另一个进程里这个页面才真的显示出来。
 *
 * 【内容来源】优先 Intent extra；为空时回读 filesDir/last_crash.txt
 * （跨进程可读的内部文件），避免 extra 丢失导致白屏。
 */
@OptIn(ExperimentalMaterial3Api::class, ExperimentalMaterial3ExpressiveApi::class)
class CrashReportActivity : ComponentActivity() {

    companion object {
        /** Intent extra：完整崩溃文本。 */
        const val EXTRA_CRASH = "crash_info"
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        // 只保留边到边：状态栏/导航栏透明 + 内容延伸 + 刘海区绘制都覆盖到。
        enableEdgeToEdge()

        val crashInfo = readCrashInfo()

        setContent {
            MusicTagEditorTheme {
                CrashReportScreen(
                    crashInfo = crashInfo,
                    onBack = { finishAndHideTask() },
                    onShare = { shareCrashInfo(crashInfo) },
                )
            }
        }
    }

    /** extra 优先，空则回读崩溃进程留下的兜底文件。 */
    private fun readCrashInfo(): String {
        intent.getStringExtra(EXTRA_CRASH)?.takeIf { it.isNotBlank() }?.let { return it }
        return runCatching {
            File(filesDir, CrashHandler.FALLBACK_FILE).readText()
        }.getOrDefault("")
    }

    /** 分享纯文本崩溃报告。 */
    private fun shareCrashInfo(info: String) {
        runCatching {
            val share = Intent(Intent.ACTION_SEND).apply {
                type = "text/plain"
                putExtra(Intent.EXTRA_TEXT, info)
            }
            startActivity(Intent.createChooser(share, getString(R.string.crash_chooser)))
        }
    }

    /** 返回：整个任务退到后台（崩溃页是独立任务，finish 后回到桌面更符合预期）。 */
    private fun finishAndHideTask() {
        if (!moveTaskToBack(true)) finish()
    }
}

/**
 * 崩溃报告页的 Compose 布局。
 *
 * 结构与 MusicListScreen / SettingsScreen 一致：
 *   Scaffold(contentWindowInsets = WindowInsets(0,0,0,0))
 *     └─ Box(fillMaxSize)
 *          ├─ 内容 Column（verticalScroll，首部留白 = 顶栏实测高度）
 *          └─ 顶栏 Column（半透明 + zIndex(1f) + onSizeChanged 实测高度）
 */
@OptIn(ExperimentalMaterial3Api::class, ExperimentalMaterial3ExpressiveApi::class)
@Composable
private fun CrashReportScreen(
    crashInfo: String,
    onBack: () -> Unit,
    onShare: () -> Unit,
) {
    val density = LocalDensity.current
    // 1px 发丝线：与另两页写法一致
    val hairline = with(density) { 1.toDp() }
    // 顶栏实测高度（px，含状态栏）—— 内容首部留白，实现"可滚到顶栏底下"
    var topBarHeightPx by remember { mutableIntStateOf(0) }
    val topBarHeight = with(density) { topBarHeightPx.toDp() }

    Scaffold(
        modifier = Modifier.fillMaxSize(),
        contentWindowInsets = WindowInsets(0, 0, 0, 0),
        containerColor = MaterialTheme.colorScheme.surface,
    ) { _ ->
        // 刻意不吃 Scaffold 给的顶部 padding：内容从屏幕顶部铺起，
        // 顶栏高度通过内容 Column 的 padding(top = topBarHeight) 实现，
        // 这样静止时正文首行仍在顶栏下方，滚动时才穿到半透明顶栏底下。
        Box(modifier = Modifier.fillMaxSize()) {

            // ============================================================
            // 内容层
            // ============================================================
            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .verticalScroll(rememberScrollState())
                    .padding(top = topBarHeight)
                    .padding(horizontal = 16.dp)
                    .displayCutoutPadding()
                    .navigationBarsPadding()
                    .imePadding(),
            ) {
                Spacer(Modifier.height(12.dp))

                // ---- 堆栈正文卡片：圆角 + 主题容器色 + 等宽字 + 可选中复制 ----
                Card(
                    shape = RoundedCornerShape(20.dp),
                    colors = CardDefaults.cardColors(
                        containerColor = MaterialTheme.colorScheme.surfaceContainerLow,
                    ),
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    SelectionContainer {
                        Text(
                            text = crashInfo.ifBlank { stringResource(R.string.crash_empty) },
                            // 等宽字体 + 稍大行距，便于扫读堆栈
                            style = TextStyle(
                                fontFamily = FontFamily.Monospace,
                                fontSize = 12.sp,
                                lineHeight = 18.sp,
                                color = MaterialTheme.colorScheme.onSurface,
                            ),
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(12.dp),
                        )
                    }
                }

                Spacer(Modifier.height(16.dp))
            }

            // ============================================================
            // 顶栏层：半透明 + zIndex + onSizeChanged 实测
            // 结构：[← 返回]  标题(weight=1f)  [分享]
            // ============================================================
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .zIndex(1f)
                    .onSizeChanged { topBarHeightPx = it.height }
                    .background(
                        if (myzxapp2.music_editor.data.AppSettingsStore.translucentTopBar)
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
                            contentDescription = stringResource(R.string.crash_back),
                        )
                    }
                    Text(
                        stringResource(R.string.crash_activity_title),
                        style = MaterialTheme.typography.titleLargeEmphasized,
                        fontWeight = FontWeight.Bold,
                        color = MaterialTheme.colorScheme.error,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.weight(1f),
                    )
                    // 分享：图标按钮放顶栏最右侧，替代原来底部的文字按钮
                    IconButton(
                        onClick = onShare,
                        shapes = IconButtonDefaults.shapes(),
                    ) {
                        Icon(
                            Icons.Rounded.Share,
                            contentDescription = stringResource(R.string.crash_share),
                        )
                    }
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
        }
    }
}