package myzxapp2.music_editor.data

import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.media.MediaMetadataRetriever
import myzxapp2.music_editor.R
import myzxapp2.music_editor.util.Strs
import java.io.File
import java.io.RandomAccessFile

/**
 * ============================================================================
 * MP4 / M4A / M4B 原生标签读取器（不依赖 jaudiotagger）
 * ============================================================================
 *
 * 【为什么必须自己写】
 * jaudiotagger 解析 MP4 容器时通过 jcodec 反射构造 Box 类，而当前依赖树里
 * jcodec 的实际版本与其期望的构造器签名不一致，运行时会抛：
 *
 *   java.lang.NoSuchMethodException:
 *     org.jcodec.containers.mp4.boxes.FileTypeBox.<init>(Header)
 *
 * 结果就是**所有 .m4a 文件都判为"无法解析该文件的内嵌标签"，并且读不到封面**。
 * 这是运行时依赖不兼容，加 ProGuard -keep 也救不回来（构造函数压根不存在）。
 *
 * 【MP4 元数据结构】
 *   moov
 *    └ udta
 *       └ meta（full box，内容前 4 字节是 version/flags）
 *          └ ilst
 *             ├ ©nam  → data → UTF-8 标题
 *             ├ ©ART  → data → UTF-8 艺术家
 *             ├ ©alb  → data → UTF-8 专辑
 *             ├ aART  → data → UTF-8 专辑艺术家
 *             ├ ©day  → data → UTF-8 年份
 *             ├ ©gen  → data → UTF-8 流派
 *             ├ ©cmt  → data → UTF-8 备注
 *             ├ ©lyr  → data → UTF-8 歌词
 *             ├ trkn  → data → 二进制（第 2-3 字节=音轨号，4-5 字节=总数）
 *             ├ disk  → data → 二进制（同 trkn）
 *             └ covr  → data → JPEG/PNG 原始图片字节
 *
 * 每个 box = 4 字节 size + 4 字节 type；size==1 时后跟 8 字节 largesize，
 * size==0 表示一直到父 box 末尾。data box 额外带 4 字节 version/flags
 * 和 4 字节 locale，负载从第 8 字节开始。
 *
 * 全程用 [RandomAccessFile] 按盒跳读，只读元数据区，不解码音频。
 * 时长 / 码率 / 采样率交给系统 [MediaMetadataRetriever]（比手写 mvhd/stsd 稳）。
 */
object Mp4TagReader {

    /** 由本解析器接管的扩展名（MP4 音频家族；不含 .mp4 视频与裸 ADTS .aac）。 */
    val EXTENSIONS = setOf("m4a", "m4b", "m4r")

    /** 封面低质量加载：长边 ≤256px（列表 52dp / 编辑页 220dp 足够），配 RGB_565 省内存。 */
    private const val MAX_ARTWORK_SIZE = 256

    /** 解析结果：文字标签 + 封面 + 音频头信息。 */
    data class Result(
        val tag: EditableTag,
        val artwork: Bitmap?,
        val durationMs: Long,
        val bitrateKbps: Int,
        val sampleRate: Int,
        val encoding: String,
    )

    /**
     * 读取一个 MP4 家族文件的标签。
     *
     * 解析失败（不是合法 MP4、文件被截断）时抛异常，由调用方兜底成
     * 「带 readError 的 MusicFile」，保持与其它格式一致的容错语义。
     *
     * @param loadArtwork false = 跳过 covr 的位图解码（列表批量读取时
     *                    关掉设置里的「加载内嵌封面」，省掉最大一块开销）
     * @param fullArtwork true = 封面按原始分辨率解码（编辑页大图专用）
     */
    fun read(
        file: File,
        loadArtwork: Boolean = true,
        fullArtwork: Boolean = false,
    ): Result {
        val items = HashMap<String, ByteArray>()

        RandomAccessFile(file, "r").use { raf ->
            val end = raf.length()
            if (end < 16) throw IllegalStateException(Strs.get(R.string.mp4_too_small))

            // 顶层：ftyp / moov / mdat / free …
            val moov = listBoxes(raf, 0L, end).firstOrNull { it.type == "moov" }
                ?: throw IllegalStateException(Strs.get(R.string.mp4_no_moov))

            // moov 的 children 里找 udta
            val udta = listBoxes(raf, moov.contentStart, moov.contentEnd)
                .firstOrNull { it.type == "udta" }

            // 有些写标签工具会把 meta 直接挂在 moov 下，两处都找
            val meta = udta?.let {
                listBoxes(raf, it.contentStart, it.contentEnd).firstOrNull { b -> b.type == "meta" }
            } ?: listBoxes(raf, moov.contentStart, moov.contentEnd)
                .firstOrNull { it.type == "meta" }

            if (meta != null) {
                // meta 是 full box：version(1)+flags(3) 之后才是子盒
                val ilst = listBoxes(raf, meta.contentStart + 4, meta.contentEnd)
                    .firstOrNull { it.type == "ilst" }

                if (ilst != null) {
                    for (item in listBoxes(raf, ilst.contentStart, ilst.contentEnd)) {
                        // 不加载封面时连 covr 的字节都不读（省下最大一块 IO）
                        if (!loadArtwork && item.type == "covr") continue
                        val data = listBoxes(raf, item.contentStart, item.contentEnd)
                            .firstOrNull { it.type == "data" } ?: continue
                        // data full box：4 字节 version/flags + 4 字节 locale
                        val payloadStart = data.contentStart + 8
                        val size = (data.contentEnd - payloadStart).toInt()
                        if (size <= 0) continue
                        raf.seek(payloadStart)
                        val bytes = ByteArray(size)
                        raf.readFully(bytes)
                        items[item.type] = bytes
                    }
                }
            }
        }

        /** 文本项：直接按 UTF-8 解（顺序执行，lambda 里读 map 很便宜）。 */
        fun text(key: String): String =
            items[key]?.toString(Charsets.UTF_8)?.trim('\u0000', ' ', '\n', '\r') ?: ""

        /** trkn / disk：8 字节，前 2 字节保留，2-3=序号，4-5=总数。 */
        fun pair(key: String): String {
            val b = items[key] ?: return ""
            if (b.size < 6) return ""
            val no = ((b[2].toInt() and 0xFF) shl 8) or (b[3].toInt() and 0xFF)
            val total = ((b[4].toInt() and 0xFF) shl 8) or (b[5].toInt() and 0xFF)
            return when {
                no == 0 -> ""
                total > 0 -> "$no/$total"
                else -> no.toString()
            }
        }

        val tag = EditableTag(
            title = text("\u00A9nam"),
            artist = text("\u00A9ART"),
            album = text("\u00A9alb"),
            albumArtist = text("aART"),
            year = text("\u00A9day"),
            track = pair("trkn"),
            disc = pair("disk"),
            genre = text("\u00A9gen"),
            comment = text("\u00A9cmt"),
            lyrics = text("\u00A9lyr"),
        )

        val artwork = items["covr"]?.let { decodeSampledBitmap(it, fullArtwork) }

        // ---- 音频头：用系统解码器取，稳且不用手写 mvhd/stsd ----
        var durationMs = 0L
        var bitrateKbps = 0
        var sampleRate = 0
        val mmr = MediaMetadataRetriever()
        try {
            mmr.setDataSource(file.absolutePath)
            durationMs = mmr.extractMetadata(MediaMetadataRetriever.METADATA_KEY_DURATION)
                ?.toLongOrNull() ?: 0L
            bitrateKbps = ((mmr.extractMetadata(MediaMetadataRetriever.METADATA_KEY_BITRATE)
                ?.toLongOrNull() ?: 0L) / 1000L).toInt()
            sampleRate = mmr.extractMetadata(MediaMetadataRetriever.METADATA_KEY_SAMPLERATE)
                ?.toIntOrNull() ?: 0
        } catch (_: Throwable) {
            // 解码器打不开也不影响标签展示，只是时长显示 --:--
        } finally {
            runCatching { mmr.release() }
        }

        return Result(
            tag = tag,
            artwork = artwork,
            durationMs = durationMs,
            bitrateKbps = bitrateKbps,
            sampleRate = sampleRate,
            // 编码描述：优先 MIME 里的具体 codec（audio/mp4a-latm → MP4A）
            encoding = "MP4",
        )
    }

    // ------------------------------------------------------------------
    // 盒（box）遍历
    // ------------------------------------------------------------------

    /**
     * 一个 MP4 盒的定位信息。
     *
     * @param type         4 字符类型（如 "moov" / "ilst" / "©nam"）
     * @param contentStart 内容起始偏移（已跳过 8/16 字节头）
     * @param contentEnd   内容结束偏移
     */
    private class Box(val type: String, val contentStart: Long, val contentEnd: Long)

    /**
     * 列出 [start, end) 范围内的同级盒。
     *
     * 遇到 size==0（延伸到文件尾）、size 越界、size < 头长 这三种异常情况
     * 一律立即停止，避免损坏文件导致死循环。
     */
    private fun listBoxes(raf: RandomAccessFile, start: Long, end: Long): List<Box> {
        val out = ArrayList<Box>()
        val fileLen = raf.length()
        val limit = minOf(end, fileLen)
        var pos = start
        while (pos + 8 <= limit) {
            raf.seek(pos)
            var size = raf.readInt().toLong() and 0xFFFFFFFFL
            val typeBytes = ByteArray(4)
            raf.readFully(typeBytes)
            // ISO-8859-1 单字节映射：0xA9 会变成 '©'，正好对上 ©nam 这类键名
            val type = String(typeBytes, Charsets.ISO_8859_1)

            var headerLen = 8L
            when {
                size == 1L -> {
                    // 64 位大盒：紧随 8 字节 largesize
                    if (pos + 16 > limit) break
                    size = raf.readLong()
                    headerLen = 16L
                }
                size == 0L -> size = limit - pos
            }

            if (size < headerLen || pos + size > limit) break
            val contentStart = pos + headerLen
            val contentEnd = pos + size
            // uuid 盒自带 16 字节扩展类型，跳过
            val extra = if (type == "uuid") 16L else 0L
            out += Box(type, contentStart + extra, contentEnd)
            pos += size
        }
        return out
    }

    /**
     * 解码内嵌封面。
     *
     * 默认（列表批量）：长边 ≤256 + RGB_565，防 OOM 且大幅省内存/GC。
     * fullSize=true（编辑页大图）：不采样、ARGB_8888，保留原始分辨率与色深。
     */
    private fun decodeSampledBitmap(data: ByteArray, fullSize: Boolean = false): Bitmap? =
        runCatching {
            val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
            BitmapFactory.decodeByteArray(data, 0, data.size, bounds)
            var sample = 1
            if (!fullSize) {
                while (bounds.outWidth / sample > MAX_ARTWORK_SIZE ||
                    bounds.outHeight / sample > MAX_ARTWORK_SIZE
                ) sample *= 2
            }
            val opts = BitmapFactory.Options().apply {
                inSampleSize = sample
                inPreferredConfig =
                    if (fullSize) Bitmap.Config.ARGB_8888 else Bitmap.Config.RGB_565
            }
            BitmapFactory.decodeByteArray(data, 0, data.size, opts)
        }.getOrNull()
}