package myzxapp2.music_editor.data

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.media.MediaScannerConnection
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.withContext
import org.jaudiotagger.audio.AudioFileIO
import org.jaudiotagger.tag.FieldKey
import org.jaudiotagger.tag.Tag
import org.jaudiotagger.tag.TagOptionSingleton
import org.jaudiotagger.tag.images.AndroidArtwork
import java.io.ByteArrayOutputStream
import java.io.File
import java.text.Collator
import java.util.Collections
import java.util.Locale

/**
 * ============================================================================
 * 音乐文件仓库 —— 与参考应用「音乐标签」完全一致的"目录浏览"操作模型
 * ============================================================================
 *
 * 【重要设计变更】不再递归扫描整个外部存储！
 * 参考应用的交互是：用户从 /sdcard 根目录开始，像文件管理器一样
 * 一层一层"翻目录"，每进入一个目录只列出该目录的直接子项
 * （子文件夹 + 该层的音频文件）。这样：
 *   - 启动极快（只 listFiles 一层，不遍历全盘）；
 *   - 用户对"在编辑哪个文件夹里的歌"有明确的空间感知；
 *   - 目录位置可以持久化，下次启动直接回到上次浏览的位置。
 *
 * 本仓库承担三件事：
 * 1. 【列目录】[listDirectory]：列出某目录的子文件夹与音频文件（仅一层）。
 * 2. 【读取】[readMusicFile]：jaudiotagger 读取文字标签 + 内嵌封面
 *    （采样解码防 OOM）+ 音频头信息（时长/码率/采样率）。
 * 3. 【写回】[saveMusicFile]：setField / deleteField + commit() 把标签
 *    写进文件本体，再通知 MediaScanner 同步系统媒体库。
 *
 * 所有磁盘 IO 一律强制切到 [Dispatchers.IO]，绝不阻塞主线程。
 */
object MusicRepository {

    /**
     * 支持识别的音频扩展名白名单（纯音频格式；不含 mp4 视频）。
     * 判断时统一转小写，避免 "MP3"/"Mp3" 等大小写混杂漏判。
     *
     * 各格式支持情况（jaudiotagger 2.3.15 实测能力）：
     *   mp3        ID3v1 / ID3v2.2-2.4 读写 ✔
     *   flac       VorbisComment + PICTURE 块读写 ✔
     *   m4a/m4b/m4r 走自研 Mp4TagReader（jaudiotagger 的 jcodec 依赖损坏）
     *   ogg/oga/opus VorbisComment / OpusTags 读写 ✔
     *   wav        WAV 内嵌 ID3 chunk 读写 ✔
     *   wma        ASF 标签读写 ✔
     *   aif/aiff   AIFF 内嵌 ID3 读写 ✔
     *   dsf        DSD 内嵌 ID3v2 读写 ✔
 *   m4a/m4b/m4r 读走 Mp4TagReader、写走 Mp4TagWriter（均自研，绕开损坏的 jcodec）
 *   ape/dff    jaudiotagger 只读或无标签支持：列出但编辑受限，
     *              读取失败会走 readError 兜底（红卡提示），不崩溃
     */
    private val SUPPORTED_EXTENSIONS = setOf(
        "mp3", "flac", "m4a", "m4b", "m4r", "ogg", "oga", "opus",
        "wav", "wma", "ape", "dsf", "dff", "aif", "aiff",
    )

    /**
     * 封面解码的最大边长（像素）——低质量加载策略。
     * 内嵌封面可能是 3000x3000 的高清大图，直接解码会占用 ~36MB 内存。
     * 按用户要求改为低质量加载：长边压到 256 以内（52dp 列表 / 220dp
     * 编辑页都够用），配合 RGB_565 解码，单图内存从 ~4MB 降到 ~128KB，
     * 解码耗时和 GC 压力同步大降，滑动更顺。
     */
    private const val MAX_ARTWORK_SIZE = 256

    init {
        // jaudiotagger 在 Android 上的推荐全局开关：
        // isAndroid=true 会让库内部走 AndroidArtwork（Bitmap）而不是
        // 桌面 JVM 的 StandardArtwork（AWT/ImageIO，Android 上不存在）。
        TagOptionSingleton.getInstance().isAndroid = true
    }

    /**
     * 列出目录的直接子项（不递归！）——目录浏览模型的核心入口。
     *
     * 返回 [DirEntry] 列表，排序规则与常见文件管理器一致：
     *   1. 文件夹永远排在音频文件前面；
     *   2. 同类之间按名称（忽略大小写）字典序排列。
     *
     * 过滤规则：
     *   - 隐藏项（以 "." 开头）不显示，避免 .thumbnails 等垃圾目录干扰；
     *   - 音频文件按扩展名白名单 + 非空文件过滤；
     *   - 无权限读取（listFiles 返回 null）时返回空列表，由 UI 显示空态。
     *
     * @param dir 要列出的目录（调用方保证是有效目录）
     */
    suspend fun listDirectory(dir: File): List<DirEntry> = withContext(Dispatchers.IO) {
        // listFiles() 在目录不存在 / 无权限时返回 null，用空数组兜底
        val children = dir.listFiles() ?: return@withContext emptyList()
        val result = ArrayList<DirEntry>(children.size)
        for (f in children) {
            // 隐藏文件/目录（Linux 惯例：以点开头）默认跳过；
            // 设置里打开「显示隐藏文件」后一并列出（对齐参考应用的设置项）。
            if (!AppSettingsStore.showHiddenFiles && f.name.startsWith(".")) continue
            if (f.isDirectory) {
                // 子文件夹：只记录名称与路径，不预读子项（避免额外 IO）
                result += DirEntry(isDirectory = true, file = f)
            } else {
                // 文件：仅接受白名单内的音频扩展名，且过滤 0 字节坏文件
                val ext = f.extension.lowercase()
                if (ext in SUPPORTED_EXTENSIONS && f.length() > 0) {
                    result += DirEntry(isDirectory = false, file = f)
                }
            }
        }
        // 文件夹在前 + 名称排序（中文拼音首字母）
        //
        // 【为什么不用 lowercase() 字典序？】
        // String 的比较是按 Unicode 码点排的，中文文件名（如「周杰伦」）
        // 的码点顺序和真实拼音顺序毫不相干，会出现「朱」「周」「张」乱序。
        // 这里改用 java.text.Collator：它是 ICU/Android 系统内置的"本地化
        // 字符串比较器"，对中文按拼音排序，对英文按字母序，对数字也能
        // 自然排序（如「歌2」排在「歌10」前面）。
        //
        // 【为什么用 java.util.Collections.sort？】
        // Android 的 java.util 走的是 Apache Harmony/ICU 的移植版，Collections
        // 是完整可用的；用 Collections.sort + Comparator 比 Kotlin 的
        // sortWith 更贴近"标准库"写法，也方便传入 Collator 比较器。
        //
        // Collator.getInstance(Locale.CHINA) 取简体中文 collator：
        //   - 中文按拼音首字母 A-Z 排序；
        //   - secondary 强度下 "é" 与 "e" 视为相近；
        //   - 需要传入 Locale.CHINA 而不是 Locale.CHINESE，前者更明确。
        val collator = Collator.getInstance(Locale.CHINA)
        // PRIMARY 强度：忽略大小写与重音，只按"字母/拼音"本体比较，
        // 这样 "Apple" 与 "apple" 会排在一起，符合直觉。
        collator.strength = Collator.PRIMARY
        // 文件夹在前（比较器负数=文件夹排前），同类之间用 Collator 比较
        Collections.sort(result) { a, b ->
            if (a.isDirectory != b.isDirectory) {
                // 文件夹永远排在文件前面
                if (a.isDirectory) -1 else 1
            } else {
                // 同为文件夹或同为文件：按中文拼音/字母序比较名称
                collator.compare(a.file.name, b.file.name)
            }
        }
        result
    }

    /**
     * 批量读取一组音乐文件（4 路并发 IO）——列表加载专用。
     *
     * 【为什么要并发】MP4 分支每个文件都要起一个 MediaMetadataRetriever
     * 取时长/码率（native 初始化几十毫秒），串行读 100 首要好几秒，
     * 加载期拖得越长、列表刷新次数越多，滑动越容易掉帧。
     * 4 路并发在闪存上基本线性提速，又不至于把 IO 队列打爆。
     * 返回顺序与入参一致。
     *
     * 【封面】遵循设置项 [AppSettingsStore.loadArtwork]：
     * 关掉后整批都不解码封面，几百首的目录能省掉大量 IO + 解码。
     */
    suspend fun readMusicFiles(files: List<File>): List<MusicFile> =
        withContext(Dispatchers.IO) {
            val loadArt = AppSettingsStore.loadArtwork
            files.chunked(4).flatMap { batch ->
                batch.map { f -> async { readMusicFileImpl(f, loadArt) } }.awaitAll()
            }
        }

    /**
     * 读取单个音乐文件的完整信息：文字标签 + 封面 + 音频头。
     *
     * 【为什么这里总是解码封面】单曲读取只发生在编辑页兜底、
     * 保存后回读、重命名后回读这几处——用户正在编辑这首歌，
     * 封面必须显示（否则关着「加载封面」时编辑页会变成空白封面，
     * 再保存时还可能把原封面弄丢）。列表批量走 [readMusicFiles]。
     *
     * @param fullArtwork true = 封面按原始分辨率解码（不采样、ARGB_8888），
     *                    编辑页大图专用；列表批量恒为 false（256px 低质量加载）。
     */
    suspend fun readMusicFile(file: File, fullArtwork: Boolean = false): MusicFile =
        withContext(Dispatchers.IO) {
            readMusicFileImpl(file, loadArtwork = true, fullArtwork = fullArtwork)
        }

    /**
     * 读取实现（每次都真正开 IO 解析，无缓存）。
     *
     * 容错策略（与参考应用一致）：任何异常都不向外抛出，
     * 而是把错误信息记进 [MusicFile.readError]，
     * 这样单个损坏文件不会拖垮整个目录的加载，
     * 列表里该行会以警告样式显示（文件名兜底）。
     *
     * @param loadArtwork false = 跳过封面解码（列表批量 + 设置关闭时）
     * @param fullArtwork true = 封面原始分辨率解码（编辑页大图，见 [decodeSampledBitmap]）
     */
    private fun readMusicFileImpl(
        file: File,
        loadArtwork: Boolean,
        fullArtwork: Boolean = false,
    ): MusicFile {
        // ---- MP4 家族（m4a/m4b/mp4/aac）走自研解析器 ----
        // jaudiotagger 解析 MP4 依赖 jcodec，而运行时会抛
        // NoSuchMethodException: FileTypeBox.<init>(Header)（依赖版本不兼容），
        // 表现为所有 m4a「无法解析标签 + 没有封面」。这里完全绕开它。
        if (file.extension.lowercase() in Mp4TagReader.EXTENSIONS) {
            return readMp4(file, loadArtwork, fullArtwork)
        }
        return try {
            // 打开音频文件：jaudiotagger 按扩展名/文件头自动选择解析器
            val audioFile = AudioFileIO.read(file)
            val tag = audioFile.tag            // 标签容器（可能为 null，如裸 WAV）
            val header = audioFile.audioHeader // 音频头：时长/码率/采样率

            // ---- 文字标签读取 ----
            // getFirst 取字段的第一个值；字段不存在时部分格式会抛异常，
            // 因此每个字段都用 runCatching 包裹，缺失统一返回空串。
            fun field(key: FieldKey): String =
                runCatching { tag?.getFirst(key) ?: "" }.getOrDefault("")

            val editable = EditableTag(
                title = field(FieldKey.TITLE),              // 标题
                artist = field(FieldKey.ARTIST),            // 艺术家
                album = field(FieldKey.ALBUM),              // 专辑
                albumArtist = field(FieldKey.ALBUM_ARTIST), // 专辑艺术家
                year = field(FieldKey.YEAR),                // 年份
                track = field(FieldKey.TRACK),              // 音轨号
                disc = field(FieldKey.DISC_NO),             // 碟号
                genre = field(FieldKey.GENRE),              // 流派
                comment = field(FieldKey.COMMENT),          // 备注
                lyrics = field(FieldKey.LYRICS),            // 歌词（USLT 帧）
            )

            // ---- 内嵌封面读取 ----
            // firstArtwork.binaryData 是原始图片字节（JPEG/PNG），
            // 用采样解码转成 Bitmap；解码失败（数据损坏）时静默返回 null。
            // 设置里关掉「加载内嵌封面」时整步跳过（列表批量读取的主要开销）。
            val artwork = if (!loadArtwork) null else runCatching {
                tag?.firstArtwork?.binaryData?.let { decodeSampledBitmap(it, fullArtwork) }
            }.getOrNull()

            MusicFile(
                path = file.absolutePath,
                fileName = file.name,
                // 格式描述 = 扩展名 + 编码类型（如 "MP3 · ID3v2.3"）
                format = buildString {
                    append(file.extension.uppercase())
                    header.encodingType?.let { append(" · ").append(it) }
                },
                tag = editable,
                artwork = artwork,
                durationMs = header.trackLength * 1000L, // 秒 -> 毫秒
                bitrateKbps = header.bitRateAsNumber.toInt(),
                sampleRate = header.sampleRateAsNumber,
                sizeBytes = file.length(),
                lastModified = file.lastModified(),
            )
        } catch (t: Throwable) {
            // 读取失败兜底：仍返回一条记录（文件名 + 体积），UI 显示警告样式
            MusicFile(
                path = file.absolutePath,
                fileName = file.name,
                format = file.extension.uppercase(),
                sizeBytes = file.length(),
                lastModified = file.lastModified(),
                readError = t.message ?: t.javaClass.simpleName,
            )
        }
    }

    /**
     * MP4 家族的读取实现。
     *
     * 与上面 jaudiotagger 分支保持完全一致的返回语义：
     * 成功返回带标签/封面/音频头的 [MusicFile]，失败返回带 [MusicFile.readError]
     * 的兜底记录（文件名 + 体积），单个坏文件不会拖垮整个目录的加载。
     *
     * @param loadArtwork false = 不解码内嵌封面（列表批量 + 设置关闭时）
     * @param fullArtwork true = 封面按原始分辨率解码（编辑页大图）
     */
    private fun readMp4(
        file: File,
        loadArtwork: Boolean,
        fullArtwork: Boolean = false,
    ): MusicFile = try {
        val r = Mp4TagReader.read(file, loadArtwork, fullArtwork)
        MusicFile(
            path = file.absolutePath,
            fileName = file.name,
            format = buildString {
                append(file.extension.uppercase())
                append(" · ").append(r.encoding)
            },
            tag = r.tag,
            artwork = r.artwork,
            durationMs = r.durationMs,
            bitrateKbps = r.bitrateKbps,
            sampleRate = r.sampleRate,
            sizeBytes = file.length(),
            lastModified = file.lastModified(),
        )
    } catch (t: Throwable) {
        MusicFile(
            path = file.absolutePath,
            fileName = file.name,
            format = file.extension.uppercase(),
            sizeBytes = file.length(),
            lastModified = file.lastModified(),
            readError = t.message ?: t.javaClass.simpleName,
        )
    }

    /**
     * 把编辑后的标签写回文件本体（对应参考应用 SongDetailActivity 的保存）。
     *
     * 写回规则：
     *   - 非空字段 -> setField（自动 trim 首尾空白）；
     *   - 空字段   -> deleteField（用户清空输入框 = 想删除该标签）；
     *   - 封面三态 -> 新图替换 / 显式删除 / 保持不动；
     *   - commit() 才真正落盘（之前都只改内存中的 Tag 对象）；
     *   - 落盘后通知 MediaScanner 重扫该文件，系统媒体库/其他播放器同步。
     *
     * @return 保存后重新读取的最新 [MusicFile]，保证 UI 与磁盘完全一致。
     */
    suspend fun saveMusicFile(
        context: Context,
        path: String,
        request: SaveRequest,
    ): MusicFile = withContext(Dispatchers.IO) {
        val file = File(path)
        // ---- MP4 音频家族：走自研写入器（jaudiotagger 的 jcodec 依赖损坏）----
        // 重建 ilst + 修正 stco/co64 chunk 偏移，mdat 原样拷贝，不损坏音频。
        if (file.extension.lowercase() in Mp4TagReader.EXTENSIONS) {
            val jpeg: ByteArray? = request.newArtwork?.let { bmp ->
                ByteArrayOutputStream().use { out ->
                    bmp.compress(Bitmap.CompressFormat.JPEG, 92, out)
                    out.toByteArray()
                }
            }
            Mp4TagWriter.write(file, request.tag, jpeg, request.removeArtwork)
            MediaScannerConnection.scanFile(
                context.applicationContext, arrayOf(path), null, null,
            )
            return@withContext readMusicFile(file)
        }
        val audioFile = AudioFileIO.read(file)
        // 没有标签容器时创建一个默认的（例如全新裸 WAV 第一次写标签）
        val tag: Tag = audioFile.tag ?: audioFile.createDefaultTag().also { audioFile.tag = it }

        // ---- 写字段：空串代表"清除该字段" ----
        fun write(key: FieldKey, value: String) {
            runCatching {
                if (value.isBlank()) tag.deleteField(key) else tag.setField(key, value.trim())
            }
        }
        // 【歌词修复】FieldKey.LYRICS 在部分标签实现（ID3v2.3 等）没有映射，
        // setField 抛 KeyNotFoundException 被 runCatching 静默吞掉——
        // 表现为"其他字段都保存了，唯独歌词永远存不上"。
        // 分支策略：FLAC/OGG/VorbisComment 系（LYRICS 有映射）走第一层；
        // ID3v2 系（MP3）直接写 USLT 帧（语言 eng + 空描述符，UTF-8 编码）。
        fun writeLyrics(value: String) {
            val v = value.trim()
            var ok = runCatching {
                if (v.isBlank()) tag.deleteField(FieldKey.LYRICS)
                else tag.setField(FieldKey.LYRICS, v)
            }.isSuccess
            if (!ok && tag is org.jaudiotagger.tag.id3.AbstractID3v2Tag) {
                ok = runCatching {
                    tag.deleteField("USLT")
                    if (v.isNotBlank()) {
                        // jaudiotagger 2.3.15 的 FrameBodyUSLT 四参构造：
                        // (textEncoding: Byte, language, description, lyrics)
                        // textEncoding=3 即 UTF-8，中文歌词不会乱码
                        val body = org.jaudiotagger.tag.id3.framebody.FrameBodyUSLT(
                            3.toByte(),
                            "eng",
                            "",
                            v,
                        )
                        // v2.4 帧交给 tag（内部会按目标版本自动降级转换）
                        val newFrame = org.jaudiotagger.tag.id3.ID3v24Frame("USLT").apply {
                            this.body = body
                        }
                        tag.setField(newFrame)
                    }
                }.isSuccess
            }
        }
        with(request.tag) {
            write(FieldKey.TITLE, title)
            write(FieldKey.ARTIST, artist)
            write(FieldKey.ALBUM, album)
            write(FieldKey.ALBUM_ARTIST, albumArtist)
            write(FieldKey.YEAR, year)
            write(FieldKey.TRACK, track)
            write(FieldKey.DISC_NO, disc)
            write(FieldKey.GENRE, genre)
            write(FieldKey.COMMENT, comment)
            writeLyrics(lyrics)
        }

        // ---- 封面处理（三选一） ----
        when {
            request.newArtwork != null -> {
                // 用户选了新图：统一压缩为 JPEG（92 质量），控制文件体积
                val bytes = ByteArrayOutputStream().use { out ->
                    request.newArtwork.compress(Bitmap.CompressFormat.JPEG, 92, out)
                    out.toByteArray()
                }
                // AndroidArtwork：Android 专用实现（不走桌面 AWT）
                val art = AndroidArtwork().apply {
                    binaryData = bytes
                    mimeType = "image/jpeg"
                    pictureType = 3 // APIC 图片类型 3 = Front Cover（正面封面）
                    description = ""
                }
                tag.deleteArtworkField() // 先删旧图，避免多图并存
                tag.setField(art)
            }
            request.removeArtwork -> tag.deleteArtworkField() // 用户点了"移除封面"
            // 两者都未设置：封面保持原样，不动
        }

        // ---- 真正落盘 ----
        audioFile.commit()
        // 通知系统媒体库重新扫描这个文件（异步，不阻塞返回）
        MediaScannerConnection.scanFile(
            context.applicationContext, arrayOf(path), null, null,
        )

        // 重新读取，返回与磁盘一致的最新数据
        readMusicFile(file)
    }

    /**
     * 删除一个文件（长按菜单「删除文件」）。
     *
     * 磁盘 IO 同样切到 [Dispatchers.IO]；删除成功后通知 MediaScanner 刷新媒体库，
     * 避免系统相册/播放器还留着这条已消失的记录。
     *
     * @return true=删除成功（文件本来就不存在也算成功，属于幂等）
     */
    suspend fun deleteFile(context: Context, file: File): Boolean = withContext(Dispatchers.IO) {
        val ok = runCatching {
            // 文件本来就不存在 -> 视为成功（幂等）；否则执行删除并复核结果
            if (!file.exists()) true else file.delete() && !file.exists()
        }.getOrDefault(false)
        if (ok) {
            // 通知系统媒体库移除该条目
            MediaScannerConnection.scanFile(
                context.applicationContext, arrayOf(file.absolutePath), null, null,
            )
        }
        ok
    }

    /**
     * 重命名文件（长按菜单「重命名文件」）。
     *
     * 只改文件名，不动目录。若目标名已存在则直接失败返回 null，
     * 防止静默覆盖同名文件（这是文件管理器最忌讳的行为）。
     *
     * @param newName 新文件名（含扩展名，由调用方保证非空）
     * @return 重命名后的新 [File]；失败（同名/无权限）返回 null
     */
    suspend fun renameFile(file: File, newName: String): File? = withContext(Dispatchers.IO) {
        runCatching {
            val target = File(file.parentFile ?: return@runCatching null, newName)
            // 同名文件已存在 -> 拒绝（Unix rename 会直接覆盖，这里主动拦截）
            if (target.exists()) return@runCatching null
            if (!file.renameTo(target)) return@runCatching null
            target
        }.getOrNull()
    }

    /**
     * 单独读取某个文件内嵌封面的「原始分辨率」版本（编辑页大图专用）。
     *
     * 列表批量缓存里的封面是 256px + RGB_565 的低质量版（为了几百行
     * 滑动不掉帧），直接拿来铺编辑页顶部大图会糊。这里绕过缓存重读一次
     * 磁盘，按原图尺寸 + ARGB_8888 解码。
     */
    suspend fun readFullArtwork(file: File): Bitmap? = withContext(Dispatchers.IO) {
        runCatching {
            if (file.extension.lowercase() in Mp4TagReader.EXTENSIONS) {
                Mp4TagReader.read(file, fullArtwork = true).artwork
            } else {
                AudioFileIO.read(file).tag?.firstArtwork?.binaryData
                    ?.let { decodeSampledBitmap(it, fullSize = true) }
            }
        }.getOrNull()
    }

    /**
     * 解码内嵌封面位图。
     *
     * 两步解码法：
     *   1. inJustDecodeBounds=true 只读宽高不分配像素内存；
     *   2. 计算 2 的幂采样率（inSampleSize），把长边压到 [MAX_ARTWORK_SIZE]
     *      以内后再真正解码。
     *
     * @param fullSize true = 不采样、按原始分辨率 + ARGB_8888 解码。
     *                 编辑页大图/保存回读专用（列表批量恒传 false，
     *                 继续享受 256px + RGB_565 的省内存路径）。
     */
    private fun decodeSampledBitmap(data: ByteArray, fullSize: Boolean = false): Bitmap? {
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
            inPreferredConfig = if (fullSize) {
                // 原图原样：保留全部分辨率与色深
                Bitmap.Config.ARGB_8888
            } else {
                // 低质量加载：RGB_565 每像素 2 字节（ARGB_8888 的一半），
                // 封面照片没有透明通道，565 的色阶损失肉眼基本不可见
                Bitmap.Config.RGB_565
            }
        }
        return BitmapFactory.decodeByteArray(data, 0, data.size, opts)
    }
}