package myzxapp2.music_editor.ui.components

import android.graphics.Bitmap
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.MusicNote
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import myzxapp2.music_editor.R
import myzxapp2.music_editor.util.Strs

/**
 * 封面图组件：有内嵌封面则显示图片，否则显示音符占位符。
 * 与参考应用列表一致 —— 识别出的图片直接显示在文件行左侧。
 *
 * @param bitmap 封面位图（可空）
 * @param size   显示尺寸
 * @param corner 圆角（MD3E 大圆角风格）
 */
@Composable
fun ArtworkImage(
    bitmap: Bitmap?,
    size: Dp,
    modifier: Modifier = Modifier,
    corner: Dp = 16.dp,
) {
    val shape = RoundedCornerShape(corner)
    if (bitmap != null) {
        // 【性能】按显示尺寸精确缩放 + remember 缓存：
        // 原实现直接把 768~1024px 的大图丢给 Image 每帧缩放绘制，
        // 一屏七八张卡就是每帧几十 MB 纹理采样，滑动掉帧的主因之一。
        // createScaledBitmap 只在 bitmap/尺寸变化时执行一次（硬件加速，很快），
        // 之后绘制的是 52dp≈156px 的小图，GPU 负担骤降。
        val px = with(LocalDensity.current) { size.roundToPx() }
        val scaled = remember(bitmap, px) {
            if (px > 0 && (bitmap.width > px || bitmap.height > px)) {
                val s = px.toFloat() / maxOf(bitmap.width, bitmap.height)
                Bitmap.createScaledBitmap(
                    bitmap,
                    maxOf(1, (bitmap.width * s).toInt()),
                    maxOf(1, (bitmap.height * s).toInt()),
                    true,
                )
            } else bitmap
        }
        Image(
            bitmap = scaled.asImageBitmap(),
            contentDescription = stringResource(R.string.album_cover),
            contentScale = ContentScale.Crop,
            modifier = modifier
                .size(size)
                .clip(shape),
        )
    } else {
        // 占位符：动态取色里的深色（inverseSurface）+ 音符图标，
        // 与"浅色卡片 + 彩色封面"形成对比，列表视觉依旧统一。
        Box(
            modifier = modifier
                .size(size)
                .clip(shape)
                .background(MaterialTheme.colorScheme.inverseSurface),
            contentAlignment = Alignment.Center,
        ) {
            Icon(
                imageVector = Icons.Rounded.MusicNote,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.inverseOnSurface,
                modifier = Modifier.size(size * 0.45f),
            )
        }
    }
}

/**
 * 把毫秒格式化为 m:ss（列表右侧时长标签用）。
 * 单位是符号不是自然语言文本，故不进 strings.xml；
 * "时长未知"的占位串则统一走 R.string.duration_unknown。
 */
fun formatDuration(ms: Long): String {
    if (ms <= 0) return Strs.get(R.string.duration_unknown)
    val totalSec = ms / 1000
    return "%d:%02d".format(totalSec / 60, totalSec % 60)
}

/** 把字节数格式化为人类可读的体积。 */
fun formatSize(bytes: Long): String = when {
    bytes >= 1L shl 30 -> "%.2f GB".format(bytes / (1L shl 30).toDouble())
    bytes >= 1L shl 20 -> "%.1f MB".format(bytes / (1L shl 20).toDouble())
    bytes >= 1L shl 10 -> "%.0f KB".format(bytes / (1L shl 10).toDouble())
    else -> "$bytes B"
}