package myzxapp2.music_editor.data

import myzxapp2.music_editor.R
import myzxapp2.music_editor.util.Strs
import java.io.ByteArrayOutputStream
import java.io.File
import java.io.FileOutputStream
import java.io.RandomAccessFile

/**
 * ============================================================================
 * MP4 / M4A 标签写入器（自研，不依赖 jaudiotagger / jcodec）
 * ============================================================================
 *
 * 【原理】MP4 的标签集中在 moov→udta→meta→ilst。写入流程：
 *   1. 定位原文件的 moov 盒，读入内存（通常几十~几百 KB）；
 *   2. 重建 ilst：按 EditableTag 生成 ©nam/©ART/…/©lyr/covr 各 item；
 *      空字段不生成 item（= 删除该标签）；未更换封面时保留原 covr 字节；
 *   3. 重建 meta/udta/moov（保留其它子盒原字节，只替换标签部分）；
 *   4. 【关键】moov 尺寸变化后，位于 moov 之后的 mdat 整体位移，
 *      必须把 trak→mdia→minf→stbl 里的 stco/co64 chunk 偏移表全部
 *      加上新旧 moov 的差值，否则播放器找不到音频数据 = 文件损坏；
 *   5. 流式写临时文件（mdat 原样拷贝，不解码不重编码），成功后原子替换。
 *
 * 任何一步失败都抛异常且不碰原文件（临时文件写入失败原文件完好）。
 */
object Mp4TagWriter {

    /**
     * 把标签写回 MP4 家族文件。
     * @param newArtwork  新封面 JPEG 字节；null = 未更换
     * @param removeArtwork true = 删除封面
     */
    fun write(file: File, tag: EditableTag, newArtwork: ByteArray?, removeArtwork: Boolean) {
        RandomAccessFile(file, "r").use { raf ->
            val fileLen = raf.length()
            val top = listBoxes(raf, 0, fileLen)
            val moov = top.firstOrNull { it.type == "moov" }
                ?: throw IllegalStateException(Strs.get(R.string.mp4_no_moov))

            // 原 moov 完整字节（含 8 字节头）
            val moovBytes = ByteArray((moov.end - moov.start).toInt())
            raf.seek(moov.start)
            raf.readFully(moovBytes)

            // 原封面字节（保留封面场景用）
            val oldCover: ByteArray? = if (newArtwork == null && !removeArtwork) {
                runCatching { extractCover(moovBytes) }.getOrNull()
            } else null

            // ---- 重建 moov ----
            val newMoov = rebuildMoov(moovBytes, tag, newArtwork, oldCover)
            val delta = newMoov.size.toLong() - moovBytes.size.toLong()

            // ---- 修正 chunk 偏移（只调整指向 moov 之后数据的偏移）----
            if (delta != 0L) fixChunkOffsets(newMoov, delta, moov.start)

            // ---- 流式写临时文件 ----
            // 【EIO 坑位】/storage/emulated/0 是 FUSE 模拟存储：
            //   1. 临时文件不能带 ".tagtmp" 这类非媒体扩展名——MediaProvider
            //      对音频目录里的陌生扩展名可能拒绝写入/落盘，close 时报
            //      "close failed: EIO"。改用同扩展名 ".tagsave.m4a"。
            //   2. close 前显式 fd.sync() 强制落盘，把错误暴露在 write/sync
            //      阶段而不是模糊的 close。
            //   3. 替换不再用 delete+renameTo（FUSE 上对 MediaProvider 持有的
            //      文件常失败）：改为【原地覆盖】——以 "rw" 打开原文件，
            //      流式写回新内容后 setLength 截断，文件 inode 不变，
            //      MediaProvider 记录仍有效。
            val tmp = File(file.parentFile, file.nameWithoutExtension + ".tagsave." + file.extension)
            val expected = fileLen + delta
            try {
                FileOutputStream(tmp).use { out ->
                    copyRange(raf, out, 0, moov.start)          // moov 之前
                    out.write(newMoov)                           // 新 moov
                    copyRange(raf, out, moov.end, fileLen)       // moov 之后（mdat 等）
                    out.flush()
                    runCatching { out.fd.sync() } // 强制落盘（FUSE 上偶发不支持，容忍）
                }
                if (tmp.length() != expected) {
                    throw IllegalStateException(
                        Strs.get(R.string.mp4_write_len_fail, tmp.length(), expected),
                    )
                }
            } catch (t: Throwable) {
                tmp.delete()
                throw t
            }
            // ---- 原地覆盖原文件（tmp 已完整落盘，此步才动原文件）----
            // 【FUSE 关键】新 moov 比旧的【小】时，绝不能先 setLength 截断再写：
            // FUSE 会把 truncate 立刻同步给 MediaProvider（is_pending/size 变更），
            // 之后的写入可能被判非法而 EIO。必须【先写完全部字节，最后才截断】；
            // 变大时无需截断（写到哪文件就多大）。
            try {
                RandomAccessFile(file, "rw").use { dst ->
                    RandomAccessFile(tmp, "r").use { src ->
                        val buf = ByteArray(64 * 1024)
                        var pos = 0L
                        while (pos < expected) {
                            val n = src.read(buf, 0, minOf(buf.size.toLong(), expected - pos).toInt())
                            if (n <= 0) throw IllegalStateException(Strs.get(R.string.mp4_tmp_read_break))
                            dst.write(buf, 0, n)
                            pos += n
                        }
                        // 只有变小时才截掉尾部残留（放在全部写入之后）
                        if (dst.length() > expected) dst.setLength(expected)
                        runCatching { dst.fd.sync() }
                    }
                }
                if (file.length() != expected) {
                    throw IllegalStateException(Strs.get(R.string.mp4_overwrite_len_fail))
                }
            } finally {
                tmp.delete()
            }
        }
    }

    // ------------------------------------------------------------------
    // moov 重建
    // ------------------------------------------------------------------

    private fun rebuildMoov(
        moov: ByteArray,
        tag: EditableTag,
        newArtwork: ByteArray?,
        oldCover: ByteArray?,
    ): ByteArray {
        val children = childBoxes(moov, 8, moov.size)
        val udta = children.firstOrNull { it.type == "udta" }

        // udta 里除 meta 外的子盒原样保留
        val udtaOthers = ByteArrayOutputStream()
        var metaChildren: List<B> = emptyList()
        var metaStart = -1
        if (udta != null) {
            for (c in childBoxes(moov, udta.contentStart, udta.end)) {
                if (c.type == "meta") {
                    // meta 是 full box：内容前 4 字节 version/flags
                    metaStart = c.contentStart + 4
                    metaChildren = childBoxes(moov, metaStart, c.end)
                } else {
                    udtaOthers.write(moov, c.start, c.end - c.start)
                }
            }
        }

        // meta 里除 ilst 外的子盒（hdlr 等）原样保留
        val metaOthers = ByteArrayOutputStream()
        var hasHdlr = false
        for (c in metaChildren) {
            if (c.type == "ilst") continue
            if (c.type == "hdlr") hasHdlr = true
            metaOthers.write(moov, c.start, c.end - c.start)
        }
        if (!hasHdlr) {
            // 无 hdlr 时用 iTunes 风格（mdir/appl），否则部分播放器不认 ilst
            metaOthers.write(defaultHdlr())
        }

        // ---- 新 ilst ----
        val ilst = ByteArrayOutputStream()
        fun text(key: String, v: String) {
            if (v.isNotBlank()) ilst.write(textItem(key, v.trim()))
        }
        text("\u00A9nam", tag.title)
        text("\u00A9ART", tag.artist)
        text("\u00A9alb", tag.album)
        text("aART", tag.albumArtist)
        text("\u00A9day", tag.year)
        text("\u00A9gen", tag.genre)
        text("\u00A9cmt", tag.comment)
        text("\u00A9lyr", tag.lyrics)
        pairItem("trkn", tag.track)?.let { ilst.write(it) }
        pairItem("disk", tag.disc)?.let { ilst.write(it) }
        val cover = newArtwork ?: oldCover
        if (cover != null && cover.isNotEmpty()) ilst.write(coverItem(cover))

        val metaContent = ByteArrayOutputStream()
        metaContent.write(ByteArray(4)) // version/flags = 0
        metaOthers.writeTo(metaContent)
        metaContent.write(box("ilst", ilst.toByteArray()))

        val udtaContent = ByteArrayOutputStream()
        udtaOthers.writeTo(udtaContent)
        udtaContent.write(box("meta", metaContent.toByteArray()))

        val moovContent = ByteArrayOutputStream()
        for (c in children) {
            if (c.type == "udta" || c.type == "meta") continue // meta 直挂 moov 的旧写法一并收编
            moovContent.write(moov, c.start, c.end - c.start)
        }
        moovContent.write(box("udta", udtaContent.toByteArray()))
        return box("moov", moovContent.toByteArray())
    }

    /** iTunes 风格 meta hdlr（handler=mdir, manufacturer=appl）。 */
    private fun defaultHdlr(): ByteArray {
        val c = ByteArrayOutputStream()
        c.write(ByteArray(8))                       // version/flags + pre_defined
        c.write("mdir".toByteArray(Charsets.US_ASCII))
        c.write("appl".toByteArray(Charsets.US_ASCII))
        c.write(ByteArray(9))                       // reserved 8 + name 终止符
        return box("hdlr", c.toByteArray())
    }

    /** 文本 item：data 盒 type=1(UTF-8) locale=0。 */
    private fun textItem(key: String, v: String): ByteArray {
        val data = ByteArrayOutputStream()
        data.write(intBytes(1))
        data.write(intBytes(0))
        data.write(v.toByteArray(Charsets.UTF_8))
        return box(key, box("data", data.toByteArray()))
    }

    /** trkn/disk item：解析 "3/12" 或 "3"，二进制 type=0。 */
    private fun pairItem(key: String, v: String): ByteArray? {
        val t = v.trim()
        if (t.isEmpty()) return null
        val no = t.substringBefore('/').trim().toIntOrNull() ?: return null
        if (no <= 0) return null
        val total = t.substringAfter('/', "").trim().toIntOrNull() ?: 0
        val payload = ByteArrayOutputStream()
        payload.write(ByteArray(2))                 // 保留
        payload.write((no shr 8) and 0xFF); payload.write(no and 0xFF)
        payload.write((total shr 8) and 0xFF); payload.write(total and 0xFF)
        if (key == "trkn") payload.write(ByteArray(2))
        val data = ByteArrayOutputStream()
        data.write(intBytes(0))                     // binary
        data.write(intBytes(0))
        data.write(payload.toByteArray())
        return box(key, box("data", data.toByteArray()))
    }

    /** covr item：JPEG type=13。 */
    private fun coverItem(jpeg: ByteArray): ByteArray {
        val data = ByteArrayOutputStream()
        data.write(intBytes(13))
        data.write(intBytes(0))
        data.write(jpeg)
        return box("covr", box("data", data.toByteArray()))
    }

    // ------------------------------------------------------------------
    // chunk 偏移修正（防文件损坏的核心）
    // ------------------------------------------------------------------

    /**
     * 遍历 moov→trak→mdia→minf→stbl，把 stco(32位)/co64(64位) 里
     * 指向 moov 之后（mdat）的 chunk 偏移全部 +delta。
     * 只沿已知容器路径下降，不会误解析 stsd 等数据盒。
     */
    private fun fixChunkOffsets(moov: ByteArray, delta: Long, moovStart: Long) {
        for (trak in childBoxes(moov, 8, moov.size)) {
            if (trak.type != "trak") continue
            for (mdia in childBoxes(moov, trak.contentStart, trak.end)) {
                if (mdia.type != "mdia") continue
                for (minf in childBoxes(moov, mdia.contentStart, mdia.end)) {
                    if (minf.type != "minf") continue
                    for (stbl in childBoxes(moov, minf.contentStart, minf.end)) {
                        if (stbl.type != "stbl") continue
                        for (b in childBoxes(moov, stbl.contentStart, stbl.end)) {
                            when (b.type) {
                                "stco" -> patchTable(moov, b.contentStart + 4, 4, delta, moovStart)
                                "co64" -> patchTable(moov, b.contentStart + 4, 8, delta, moovStart)
                            }
                        }
                    }
                }
            }
        }
    }

    /** table 布局：count(4B) + count 个偏移。width=4(stco)/8(co64)。 */
    private fun patchTable(buf: ByteArray, pos: Int, width: Int, delta: Long, moovStart: Long) {
        val count = readInt(buf, pos)
        var p = pos + 4
        for (i in 0 until count) {
            if (width == 4) {
                val off = readInt(buf, p).toLong() and 0xFFFFFFFFL
                if (off > moovStart) writeInt(buf, p, (off + delta).toInt())
            } else {
                val off = readLong(buf, p)
                if (off > moovStart) writeLong(buf, p, off + delta)
            }
            p += width
        }
    }

    // ------------------------------------------------------------------
    // 盒解析 / 工具
    // ------------------------------------------------------------------

    private class B(val type: String, val start: Int, val contentStart: Int, val end: Int)

    /** 列出字节缓冲内 [from, to) 的同级盒（不越界、防死循环）。 */
    private fun childBoxes(buf: ByteArray, from: Int, to: Int): List<B> {
        val out = ArrayList<B>()
        var pos = from
        while (pos + 8 <= to) {
            var size = readInt(buf, pos).toLong() and 0xFFFFFFFFL
            val type = String(buf, pos + 4, 4, Charsets.ISO_8859_1)
            var header = 8
            if (size == 1L) {
                if (pos + 16 > to) break
                size = readLong(buf, pos + 8)
                header = 16
            } else if (size == 0L) size = (to - pos).toLong()
            if (size < header || pos + size > to) break
            out += B(type, pos, pos + header, (pos + size).toInt())
            pos += size.toInt()
        }
        return out
    }

    /** 文件级盒定位（RandomAccessFile 版，含 64 位大盒）。 */
    private class FB(val type: String, val start: Long, val end: Long)

    private fun listBoxes(raf: RandomAccessFile, from: Long, to: Long): List<FB> {
        val out = ArrayList<FB>()
        var pos = from
        while (pos + 8 <= to) {
            raf.seek(pos)
            var size = raf.readInt().toLong() and 0xFFFFFFFFL
            val tb = ByteArray(4); raf.readFully(tb)
            val type = String(tb, Charsets.ISO_8859_1)
            if (size == 1L) { if (pos + 16 > to) break; size = raf.readLong() }
            else if (size == 0L) size = to - pos
            if (size < 8 || pos + size > to) break
            out += FB(type, pos, pos + size)
            pos += size
        }
        return out
    }

    /** 从原 moov 提取 covr 原始字节（保留封面场景）。 */
    private fun extractCover(moov: ByteArray): ByteArray? {
        val udta = childBoxes(moov, 8, moov.size).firstOrNull { it.type == "udta" } ?: return null
        val meta = childBoxes(moov, udta.contentStart, udta.end).firstOrNull { it.type == "meta" } ?: return null
        val ilst = childBoxes(moov, meta.contentStart + 4, meta.end).firstOrNull { it.type == "ilst" } ?: return null
        val covr = childBoxes(moov, ilst.contentStart, ilst.end).firstOrNull { it.type == "covr" } ?: return null
        val data = childBoxes(moov, covr.contentStart, covr.end).firstOrNull { it.type == "data" } ?: return null
        val ps = data.contentStart + 8
        if (ps >= data.end) return null
        return moov.copyOfRange(ps, data.end)
    }

    private fun box(type: String, content: ByteArray): ByteArray {
        val out = ByteArrayOutputStream(content.size + 8)
        out.write(intBytes(content.size + 8))
        out.write(type.toByteArray(Charsets.ISO_8859_1))
        out.write(content)
        return out.toByteArray()
    }

    private fun intBytes(v: Int) = byteArrayOf(
        (v ushr 24).toByte(), (v ushr 16).toByte(), (v ushr 8).toByte(), v.toByte(),
    )

    private fun readInt(b: ByteArray, p: Int): Int =
        ((b[p].toInt() and 0xFF) shl 24) or ((b[p + 1].toInt() and 0xFF) shl 16) or
            ((b[p + 2].toInt() and 0xFF) shl 8) or (b[p + 3].toInt() and 0xFF)

    private fun readLong(b: ByteArray, p: Int): Long {
        var v = 0L
        for (i in 0 until 8) v = (v shl 8) or (b[p + i].toLong() and 0xFF)
        return v
    }

    private fun writeInt(b: ByteArray, p: Int, v: Int) {
        b[p] = (v ushr 24).toByte(); b[p + 1] = (v ushr 16).toByte()
        b[p + 2] = (v ushr 8).toByte(); b[p + 3] = v.toByte()
    }

    private fun writeLong(b: ByteArray, p: Int, v: Long) {
        for (i in 0 until 8) b[p + i] = (v ushr (56 - i * 8)).toByte()
    }

    private fun copyRange(raf: RandomAccessFile, out: FileOutputStream, from: Long, to: Long) {
        if (to <= from) return
        raf.seek(from)
        val buf = ByteArray(64 * 1024)
        var remain = to - from
        while (remain > 0) {
            val n = raf.read(buf, 0, minOf(buf.size.toLong(), remain).toInt())
            if (n <= 0) throw IllegalStateException(Strs.get(R.string.mp4_read_break))
            out.write(buf, 0, n)
            remain -= n
        }
    }
}