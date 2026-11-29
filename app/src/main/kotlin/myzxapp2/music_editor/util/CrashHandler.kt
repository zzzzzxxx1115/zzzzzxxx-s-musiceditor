package myzxapp2.music_editor.util

import android.app.Application
import android.content.Context
import android.content.Intent
import android.os.Build
import android.os.Process
import android.os.SystemClock
import myzxapp2.music_editor.CrashReportActivity
import myzxapp2.music_editor.R
import java.io.File
import java.io.PrintWriter
import java.io.StringWriter
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.concurrent.atomic.AtomicBoolean

/**
 * ============================================================================
 * 全局未捕获异常处理器（参考项目 myzxapp.utils.UncaughtExceptionHandler 的
 * Compose/Kotlin 版）
 * ============================================================================
 *
 * 捕获所有未被 try-catch 处理的异常 → 收集崩溃信息 → 写日志 → 跳崩溃报告页。
 *
 * 【与原实现的三处刻意差异】
 *  1. 崩溃页跑在**独立进程** `:crash`（见 Manifest 的 android:process）。
 *     若在同一个进程里 startActivity 后立刻杀进程，主线程 Looper 已经死了，
 *     Activity 永远创建不出来（表现为"崩了但什么都不显示"）。分进程后
 *     系统会另起一个进程渲染崩溃页，本进程可以放心 kill。
 *  2. 崩溃页运行在**新进程 + 可能新实例**，Intent extra 之外再落一份
 *     内部存储文件 last_crash.txt 兜底（extra 丢失/被系统清理时仍能显示）。
 *  3. 用 AtomicBoolean 防"二次崩溃无限循环"：崩溃页自己再崩时直接静默退出。
 *
 * 用法：MusicApplication.onCreate 里 [init] 一次即可。
 */
object CrashHandler : Thread.UncaughtExceptionHandler {

    /** 崩溃页所在进程名后缀（与 Manifest 的 android:process 保持一致）。 */
    private const val CRASH_PROCESS_SUFFIX = ":crash"

    /** 崩溃信息兜底文件（应用内部存储，跨进程可读，无需任何权限）。 */
    const val FALLBACK_FILE = "last_crash.txt"

    private var defaultHandler: Thread.UncaughtExceptionHandler? = null
    private var appContext: Context? = null

    /** 只允许处理一次崩溃，防止崩溃页自身异常导致无限重启。 */
    private val handling = AtomicBoolean(false)

    /**
     * 安装全局处理器。
     * 崩溃页进程（`:crash`）不安装——它再崩就没必要再跳自己了。
     */
    fun init(context: Context) {
        if (Application.getProcessName().endsWith(CRASH_PROCESS_SUFFIX)) return
        if (Thread.getDefaultUncaughtExceptionHandler() === this) return
        appContext = context.applicationContext
        defaultHandler = Thread.getDefaultUncaughtExceptionHandler()
        Thread.setDefaultUncaughtExceptionHandler(this)
    }

    override fun uncaughtException(thread: Thread, throwable: Throwable) {
        val ctx = appContext ?: run {
            defaultHandler?.uncaughtException(thread, throwable)
            return
        }
        // 二次崩溃：不再跳转，直接结束进程，避免崩溃循环
        if (!handling.compareAndSet(false, true)) {
            killProcess()
            return
        }
        val info = try {
            collectErrorInfo(ctx, thread, throwable)
        } catch (e: Throwable) {
            "崩溃信息收集失败：${e.javaClass.simpleName}: ${e.message}"
        }

        // 1) 落 HTML 日志（与全应用日志同一个文件，方便回溯）
        try {
            LogWriter.log("崩溃", info)
        } catch (_: Throwable) {
            // 日志失败不影响跳崩溃页
        }
        // 2) 落内部文件兜底
        try {
            File(ctx.filesDir, FALLBACK_FILE).writeText(info)
        } catch (_: Throwable) {
        }

        // 3) 跳崩溃报告页（独立进程，所以下面敢放心杀本进程）
        try {
            val intent = Intent(ctx, CrashReportActivity::class.java).apply {
                putExtra(CrashReportActivity.EXTRA_CRASH, info)
                addFlags(
                    Intent.FLAG_ACTIVITY_NEW_TASK or
                        Intent.FLAG_ACTIVITY_CLEAR_TOP or
                        Intent.FLAG_ACTIVITY_NO_ANIMATION,
                )
            }
            ctx.startActivity(intent)
            // 给系统一点时间真正把崩溃页进程拉起来，再结束自己
            SystemClock.sleep(300)
        } catch (e: Throwable) {
            try {
                LogWriter.log("崩溃", "崩溃页启动失败：${e.javaClass.simpleName}: ${e.message}")
            } catch (_: Throwable) {
            }
        }
        killProcess()
    }

    /** 收集崩溃详细信息（时间 / 线程 / 设备 / 异常类型 / 堆栈 / cause 链）。 */
    private fun collectErrorInfo(ctx: Context, thread: Thread, throwable: Throwable): String {
        val sb = StringBuilder()
        val dateFormat = SimpleDateFormat("yyyy-MM-dd HH:mm:ss", Locale.getDefault())

        // 全部走资源字符串，方便后续国际化
        sb.append(ctx.getString(R.string.crash_report_title)).append('\n')
        sb.append(ctx.getString(R.string.crash_time, dateFormat.format(Date()))).append('\n')
        sb.append(ctx.getString(R.string.crash_thread, thread.name)).append('\n')
        sb.append(
            ctx.getString(R.string.crash_system_version, Build.VERSION.RELEASE, Build.VERSION.SDK_INT),
        ).append('\n')
        sb.append(ctx.getString(R.string.crash_model, Build.MODEL)).append('\n')
        sb.append(ctx.getString(R.string.crash_brand, Build.BRAND)).append("\n\n")

        sb.append(ctx.getString(R.string.crash_type, throwable.javaClass.simpleName)).append('\n')
        sb.append(
            ctx.getString(
                R.string.crash_message,
                throwable.message ?: ctx.getString(R.string.crash_no_message),
            ),
        ).append("\n\n")

        sb.append(ctx.getString(R.string.crash_stack)).append('\n')
        val sw = StringWriter()
        throwable.printStackTrace(PrintWriter(sw))
        sb.append(sw)

        // cause 链
        var cause: Throwable? = throwable.cause
        while (cause != null) {
            sb.append('\n')
                .append(
                    ctx.getString(
                        R.string.crash_caused_by,
                        cause.javaClass.simpleName,
                        cause.message ?: ctx.getString(R.string.crash_no_message),
                    ),
                )
                .append('\n')
            cause = cause.cause
        }
        return sb.toString()
    }

    /** 收尾：结束本进程（交给系统按正常崩溃流程处理）。 */
    private fun killProcess() {
        try {
            Process.killProcess(Process.myPid())
        } catch (_: Throwable) {
        }
        System.exit(10)
    }
}