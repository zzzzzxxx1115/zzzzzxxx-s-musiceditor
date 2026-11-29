package myzxapp2.music_editor.ui.components

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.detectVerticalDragGestures
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.launch
import kotlin.math.roundToInt

/**
 * ============================================================================
 * 快速滚动条（对齐参考应用 com.l4digital.fastscroll.FastScrollRecyclerView）
 * ============================================================================
 *
 * 【参考应用行为】
 *   右侧一条细轨道 + 可拖拽手柄，拖动时手柄加粗并弹出圆形气泡，
 *   气泡里显示当前落点条目的「章节名」（参考应用是文件名的首字母）。
 *   松手后气泡收起，只留一条淡淡的轨道。
 *
 * 【手柄位置的算法（重点，曾踩坑）】
 *   错误做法：fraction = index / (count - 1)。
 *     LazyColumn 滚到最底时最后几行是【同屏一起可见】的，
 *     firstVisibleItemIndex 永远到不了 count-1；条目越少误差越大——
 *     20 行、一屏 8 行时到底部 index 只有 12，手柄卡在 60%，
 *     松手后按真实 index 重算就"回弹到中间"。600 项时误差被稀释才看不出。
 *   正确做法（见 [scrollGeometryOf]）：用可见项估算平均行高与视口行数，
 *     maxFirstIndex = count - viewportRows
 *     fraction      = (firstIndex + firstOffset / avgRow) / maxFirstIndex
 *   并补一条兜底：末项已完整进入视口 = 真到底，直接取 1.0。
 *   内容不足一屏（maxFirstIndex <= 0）时整个控件不显示。
 *
 * 气泡位于滚动条左侧，因此控件需要放在不裁剪子元素的父容器中。
 *
 * @param listState     被控制的 LazyColumn 状态
 * @param itemCount     条目总数（<=1 或不足一屏时整个控件不显示）
 * @param labelProvider 给定下标返回气泡要显示的短文本（如首字母）
 * @param width         触控区宽度（含左右留白，太窄不好按）
 */
@Composable
fun FastScroller(
    listState: LazyListState,
    itemCount: Int,
    labelProvider: (Int) -> String,
    modifier: Modifier = Modifier,
    width: Dp = 30.dp,
) {
    if (itemCount <= 1) return
    val scope = rememberCoroutineScope()
    val density = LocalDensity.current
    val handleHeight = 44.dp
    val handlePx = with(density) { handleHeight.toPx() }
    val bubbleSize = 44.dp
    val bubbleSizePx = with(density) { bubbleSize.toPx() }
    val gapPx = with(density) { 6.dp.toPx() }

    // 拖动中 / 拖动落点条目（仅用于气泡文字）/ 控件实测高度
    var dragging by remember { mutableStateOf(false) }
    var dragLabelIndex by remember { mutableIntStateOf(0) }
    var controlHeight by remember { mutableFloatStateOf(0f) }

    // 滚动几何：手柄比例 + 可滚到的最大 firstVisibleItemIndex。
    // 这里刻意保留 State 对象本身（而不是解包后的值）：seekTo 在手指事件时
    // 要读【当时最新】的 maxFirstIndex，而 pointerInput 的 key 里绝不能放它
    // （否则每滚一格都会重建手势检测，拖动会中断）。
    val geomState = remember(itemCount) {
        derivedStateOf { scrollGeometryOf(listState, itemCount) }
    }
    val geom by geomState
    // 内容不足一屏：滚动条没有意义，整体不显示
    if (!geom.scrollable) return

    val fraction = geom.progress
    val firstIndex by remember { derivedStateOf { listState.firstVisibleItemIndex } }
    // 气泡文字：拖动时跟手指，静止时跟列表当前位置
    val index = if (dragging) dragLabelIndex else firstIndex

    val trackColor = MaterialTheme.colorScheme.outlineVariant
    val handleColor = MaterialTheme.colorScheme.primary
    val bubbleColor = MaterialTheme.colorScheme.primary
    val bubbleText = MaterialTheme.colorScheme.onPrimary

    /** 按手指纵坐标定位列表：滚动量用 maxFirstIndex 做分母，气泡文字用全局条目序号。 */
    fun seekTo(y: Float) {
        // 读 State 而不是局部 geom：手指按下后列表会不断滚动，分母必须是最新值
        val maxFirst = geomState.value.maxFirstIndex
        val usable = (controlHeight - handlePx).coerceAtLeast(1f)
        val f = ((y - handlePx / 2f) / usable).coerceIn(0f, 1f)
        dragLabelIndex = (f * (itemCount - 1)).roundToInt().coerceIn(0, itemCount - 1)
        val target = (f * maxFirst).roundToInt().coerceIn(0, maxFirst)
        // 直接定位，不做逐帧动画：拖到哪就是哪，跟手无延迟
        scope.launch { listState.scrollToItem(target) }
    }

    Box(
        modifier = modifier
            .width(width)
            .fillMaxHeight()
            .onSizeChanged { controlHeight = it.height.toFloat() }
            .pointerInput(itemCount) {
                detectVerticalDragGestures(
                    onDragStart = { offset ->
                        dragging = true
                        seekTo(offset.y)
                    },
                    onDragEnd = { dragging = false },
                    onDragCancel = { dragging = false },
                    onVerticalDrag = { change, _ ->
                        change.consume()
                        seekTo(change.position.y)
                    },
                )
            },
    ) {
        // ---- 轨道 + 手柄（一块 Canvas 画完）----
        Canvas(Modifier.fillMaxSize()) {
            val usable = (size.height - handlePx).coerceAtLeast(1f)
            val handleTop = fraction * usable
            val centerX = size.width / 2f
            val trackW = 3.dp.toPx()
            // 轨道：始终显示的淡色细条
            drawRoundRect(
                color = trackColor.copy(alpha = if (dragging) 0.55f else 0.30f),
                topLeft = Offset(centerX - trackW / 2f, 0f),
                size = Size(trackW, size.height),
                cornerRadius = CornerRadius(trackW / 2f, trackW / 2f),
            )
            // 手柄：拖动时变粗变亮，提示"已抓住"
            val handleW = (if (dragging) 7.dp else 5.dp).toPx()
            drawRoundRect(
                color = if (dragging) handleColor else handleColor.copy(alpha = 0.75f),
                topLeft = Offset(centerX - handleW / 2f, handleTop),
                size = Size(handleW, handlePx),
                cornerRadius = CornerRadius(handleW / 2f, handleW / 2f),
            )
        }

        // ---- 拖动气泡：显示在滚动条左侧，垂直位置跟随手柄 ----
        if (dragging) {
            val usablePx = (controlHeight - handlePx).coerceAtLeast(0f)
            val bubbleTopPx = (fraction * usablePx + handlePx / 2f - bubbleSizePx / 2f)
                .coerceIn(0f, (controlHeight - bubbleSizePx).coerceAtLeast(0f))
            Box(
                modifier = Modifier
                    .align(Alignment.TopStart)
                    .offset {
                        // 相对控件左上角向左移出：气泡宽度 + 间距，使其落在滚动条左侧
                        IntOffset(
                            x = -(bubbleSizePx + gapPx).roundToInt(),
                            y = bubbleTopPx.roundToInt(),
                        )
                    }
                    .size(bubbleSize)
                    .clip(CircleShape)
                    .background(bubbleColor),
                contentAlignment = Alignment.Center,
            ) {
                Text(
                    text = labelProvider(index),
                    color = bubbleText,
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.Bold,
                    textAlign = TextAlign.Center,
                    maxLines = 1,
                )
            }
        }
    }
}

/**
 * [scrollGeometryOf] 的结果。
 *
 * @param progress      手柄在轨道上的比例 0..1
 * @param maxFirstIndex 列表能滚到的最大 firstVisibleItemIndex（拖动的映射分母）
 * @param scrollable    内容是否超出一屏（false 时滚动条应整体隐藏）
 */
private data class ScrollGeom(
    val progress: Float,
    val maxFirstIndex: Int,
    val scrollable: Boolean,
)

/**
 * 从 [LazyListState] 的布局信息推算真实滚动进度。
 *
 * 平均行高用「可见项首尾跨度 / 可见项数」估算——这个跨度天然包含
 * verticalArrangement 的行间距，比只取单项 size 更准。
 */
private fun scrollGeometryOf(state: LazyListState, itemCount: Int): ScrollGeom {
    val info = state.layoutInfo
    val visible = info.visibleItemsInfo
    if (itemCount <= 1 || visible.isEmpty() || info.viewportSize.height <= 0) {
        return ScrollGeom(0f, 0, scrollable = false)
    }
    val first = visible.first()
    val last = visible.last()
    val viewportH = info.viewportSize.height
    val span = last.offset + last.size - first.offset
    val avgRow = if (visible.size >= 2 && span > 0) span.toFloat() / visible.size
    else last.size.toFloat().coerceAtLeast(1f)
    // 视口能容纳几行（可为小数）→ 首个可见项最多能滚到哪儿
    val maxFirst = itemCount - viewportH.toFloat() / avgRow
    if (maxFirst <= 0.5f) return ScrollGeom(0f, 0, scrollable = false)

    // 当前"连续滚动位置"：整项 + 首项已滚出的部分
    val pos = state.firstVisibleItemIndex +
        state.firstVisibleItemScrollOffset / avgRow
    // 兜底：末项已完整进入视口 = 确实滚到底了，直接给满格，杜绝误差回弹
    val atBottom = last.index == itemCount - 1 &&
        last.offset + last.size <= viewportH + 1
    val progress = if (atBottom) 1f else (pos / maxFirst).coerceIn(0f, 1f)
    return ScrollGeom(
        progress = progress,
        maxFirstIndex = maxFirst.roundToInt().coerceAtLeast(0),
        scrollable = true,
    )
}

/**
 * 从名称取"章节标签"：字母转大写，中文/数字原样取第一个字符。
 * 参考应用气泡里显示的就是这种单字符标签。
 */
fun sectionLabelOf(name: String): String {
    val c = name.trim().firstOrNull() ?: return "?"
    return if (c.isLetter()) c.uppercaseChar().toString() else c.toString()
}