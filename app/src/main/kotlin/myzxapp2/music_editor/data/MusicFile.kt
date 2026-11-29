package myzxapp2.music_editor.data

import android.graphics.Bitmap
import myzxapp2.music_editor.R
import myzxapp2.music_editor.util.Strs
import java.io.File

/**
 * 目录浏览模型中的一个条目 —— 要么是子文件夹，要么是一个音频文件。
 *
 * 参考应用「音乐标签」的主界面就是这种"文件管理器式"列表：
 * 用户自己翻目录（从 /sdcard 开始一层层进入），而不是应用全盘递归扫描。
 *
 * @param isDirectory true=子文件夹（点击进入下一层）；false=音频文件（点击进编辑页）
 * @param file        对应的 java.io.File（提供名称/路径/体积等）
 * @param music       音频文件解析后的标签数据；文件夹恒为 null。
 *                    渐进加载：先上屏 DirEntry（music=null 显示文件名兜底），
 *                    后台解析完成后再替换为带 music 的条目。
 */
data class DirEntry(
    val isDirectory: Boolean,
    val file: File,
    val music: MusicFile? = null,
)

/**
 * 一首音乐文件在内存中的完整模型。
 *
 * 与参考应用「音乐标签」的 MusicInfo 对应：
 * - 用户浏览目录时逐层列出音频文件（不做全盘递归扫描）；
 * - 用标签库读取内嵌的文字标签与封面图片；
 * - 编辑后把新标签写回文件本体。
 *
 * @param path        文件绝对路径（唯一标识，作为列表 key 与导航参数）
 * @param fileName    文件名（含扩展名），标签缺失时的兜底显示
 * @param format      音频容器格式描述，如 "MP3 · ID3v2.3"
 * @param tag         可编辑的文字标签集合
 * @param artwork     内嵌封面位图（可能为空）
 * @param durationMs  时长（毫秒）
 * @param bitrateKbps 比特率（kbps）
 * @param sampleRate  采样率（Hz）
 * @param sizeBytes   文件体积
 * @param lastModified 读取时的文件修改时间（毫秒）——目录缓存的校验依据：
 *                    重新进入目录时，只有 size 或 mtime 变过的文件才重新解析
 * @param readError   读取失败时的错误说明（不为空则该行显示警告样式）
 */
data class MusicFile(
    val path: String,
    val fileName: String,
    val format: String = "",
    val tag: EditableTag = EditableTag(),
    val artwork: Bitmap? = null,
    val durationMs: Long = 0L,
    val bitrateKbps: Int = 0,
    val sampleRate: Int = 0,
    val sizeBytes: Long = 0L,
    val lastModified: Long = 0L,
    val readError: String? = null,
) {
    /** 展示标题：优先标签标题，其次去掉扩展名的文件名。 */
    val displayTitle: String
        get() = tag.title.ifBlank { fileName.substringBeforeLast('.') }

    /** 展示艺术家：标签缺失时显示占位符（strings.xml: unknown_artist）。 */
    val displayArtist: String
        get() = tag.artist.ifBlank { Strs.get(R.string.unknown_artist) }

    /** 展示专辑（strings.xml: unknown_album）。 */
    val displayAlbum: String
        get() = tag.album.ifBlank { Strs.get(R.string.unknown_album) }
}

/**
 * 可编辑的文字标签集合（与参考应用编辑页中的字段一一对应）。
 * 全部使用 String，便于直接绑定 TextField；写回时再按需转换数字。
 */
data class EditableTag(
    val title: String = "",
    val artist: String = "",
    val album: String = "",
    val albumArtist: String = "",
    val year: String = "",
    val track: String = "",
    val disc: String = "",
    val genre: String = "",
    val comment: String = "",
    val lyrics: String = "",
)

/**
 * 保存时的意图：文字标签 + 封面操作。
 *
 * @param tag           新的文字标签
 * @param newArtwork    用户新选择的封面位图；null 表示未更换
 * @param removeArtwork 是否删除原有封面
 */
data class SaveRequest(
    val tag: EditableTag,
    val newArtwork: Bitmap? = null,
    val removeArtwork: Boolean = false,
)

// 注：目录浏览模型下排序固定为"文件夹在前 + 名称字典序"（见 MusicRepository.listDirectory），
// 不再需要 SortMode 枚举。