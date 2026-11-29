package myzxapp2.music_editor.util

import android.content.Context
import android.os.Environment
import android.text.TextUtils
import android.util.Log
import java.io.File
import java.io.FileWriter
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/**
 * ============================================================================
 * HTML 日志写入器（从参考项目 myzxapp.utils.LogWriter 移植为 Kotlin）
 * ============================================================================
 *
 * 功能说明：
 * 1. 日志追加写入 /sdcard/Download/zxapp_music/music_editor_log.html；
 * 2. 文件不存在时自动创建目录和文件，并写入样式头；
 * 3. 线程安全（synchronized），可在任意线程调用；
 * 4. 写入失败只记录 logcat，不抛异常 —— 日志组件绝不反过来搞崩应用。
 *
 * 使用方式：
 *   LogWriter.init(context)          // 应用启动时初始化一次（Application.onCreate）
 *   LogWriter.log("消息")
 *   LogWriter.log("标题", "消息")
 *   LogWriter.logError("出错了", e)
 */
object LogWriter {

    /** 日志文件名 */
    const val HISTORY_FILE_NAME = "music_editor_log.html"

    /** 全局默认日志目录：/sdcard/Download/zxapp_music */
    val DEFAULT_DIR: String = File(
        Environment.getExternalStorageDirectory(),
        "Download" + File.separator + "zxapp_music",
    ).absolutePath

    /** logcat 标签 */
    private const val TAG = "LogWriter"

    private val LOG_LOCK = Any()

    /** 是否已初始化（未初始化时 log 静默丢弃，不崩溃） */
    @Volatile
    private var inited = false

    private lateinit var dir: File
    private lateinit var dirPath: String
    private lateinit var historyFile: File

    private val dateFormat =
        SimpleDateFormat("yyyy-MM-dd HH:mm:ss", Locale.getDefault())

    // ==================== 初始化入口 ====================

    /** 初始化全局实例（重复调用无副作用）。 */
    fun init(context: Context, logDir: String = DEFAULT_DIR): File {
        synchronized(LOG_LOCK) {
            if (!inited) {
                dirPath = logDir
                dir = File(logDir)
                historyFile = File(dir, HISTORY_FILE_NAME)
                inited = true
            }
            return historyFile
        }
    }

    // ==================== 静态便捷入口 ====================

    /** 写一条日志（未 init 时仅打 logcat）。 */
    fun log(msg: String?) {
        if (inited) writeHistory("", msg ?: "null")
    }

    /** 写一条日志（标题 + 正文）。 */
    fun log(title: String?, msg: String?) {
        if (inited) writeHistory(title ?: "", msg ?: "null")
    }

    /** 写一条错误日志（自动拼接异常类名与消息）。 */
    fun logError(msg: String?, t: Throwable?) {
        if (!inited) return
        if (t == null) writeHistory("", msg ?: "null")
        else writeError(msg ?: "", t)
    }

    // ==================== 实例方法 ====================

    fun dir(): File = dir

    fun dirPath(): String = dirPath

    /** 日志文件对象 */
    fun historyFile(): File = historyFile

    /** 日志文件完整路径 */
    fun historyFilePath(): String = historyFile.absolutePath

    /** 写错误日志：msg → ExceptionClass: message */
    fun writeError(msg: String, t: Throwable) {
        writeHistory(
            "ERROR",
            "$msg → ${t.javaClass.simpleName}: ${t.message}",
        )
    }

    /**
     * 追加一条 HTML 日志。
     *
     * 写入失败只返回 false 并打 logcat，不抛异常。
     * @param title 标题（可为空，为空时只显示 body）
     * @param body  正文
     * @return true 表示写入成功
     */
    fun writeHistory(title: String, body: String): Boolean {
        synchronized(LOG_LOCK) {
            return try {
                val timestamp = dateFormat.format(Date())

                if (!dir.exists() && !dir.mkdirs()) {
                    Log.w(TAG, "日志目录创建失败（可能未授予所有文件访问权限）: $dirPath")
                    return false
                }

                val isNew = !historyFile.exists() || historyFile.length() == 0L

                val entry = String.format(
                    Locale.US,
                    "\n<p class=\"history-time\">%s</p>\n<p class=\"history-title\">%s</p>\n",
                    timestamp,
                    escapeHtml(if (title.isEmpty()) body else "$title $body"),
                )

                FileWriter(historyFile, true).use { writer ->
                    if (isNew) writer.write(styleBlock())
                    writer.write(entry)
                }
                true
            } catch (e: Exception) {
                // 只记录 logcat，不向上抛，避免日志失败导致业务崩溃
                Log.e(TAG, "写日志失败: $dirPath", e)
                false
            }
        }
    }

    /** HTML 转义，防止日志内容中的 < > & 破坏页面结构。 */
    private fun escapeHtml(s: String?): String =
        if (s == null) "null" else TextUtils.htmlEncode(s).replace("\n", "<br>")

    /** 首次写入时注入的完整样式头（原实现放 strings.xml，这里内联）。 */
    private fun styleBlock(): String = 
"""
<!DOCTYPE html>
<html lang="zh">
<head>
<meta charset="utf-8">
<meta name="viewport" content="width=device-width, initial-scale=1">
<title>朕的音乐 Log</title>
<style>
body { font-family: sans-serif; margin: 16px; background: #fafafa; color: #222; }
p.history-time { color: #888; font-size: 12px; margin: 14px 0 2px; border-top: 1px solid #eee; padding-top: 8px; }
a.history-link { display: block; margin: 0 0 4px; font-size: 14px; word-break: break-all; color: #212121; text-decoration: none; }
a.history-link:active { opacity: 0.6; }
@media (prefers-color-scheme: dark) {
  body { background: #121212; color: #ddd; }
  p.history-time { border-top-color: #333; }
  a.history-link { color: #121212; }
}
</style>
</head>
<body>
<h3>朕的音乐日志</h3>
"""
}
