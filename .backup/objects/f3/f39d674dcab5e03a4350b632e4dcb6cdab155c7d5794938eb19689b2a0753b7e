package myzxapp2.music_editor.util

import android.content.Context

/**
 * 非 Composable 层（data / ViewModel 回调）读取资源字符串的入口。
 *
 * 项目里所有可视文本都放在 res/values/strings.xml；Compose 侧用
 * stringResource()，但数据层（如 MP4 解析异常消息、Snackbar 文本）
 * 拿不到 Composable 上下文，统一经这里取，避免把中文硬编码回 Kotlin。
 *
 * 由 MusicApplication.onCreate 调 [init]。
 */
object Strs {

    private var app: Context? = null

    fun init(context: Context) {
        if (app == null) app = context.applicationContext
    }

    /** 取字符串；未初始化（如单元测试）时回落到资源名本身，不抛异常。 */
    fun get(resId: Int, vararg args: Any): String =
        app?.getString(resId, *args) ?: ""
}