package myzxapp2.music_editor

import android.app.Application
import coil3.ImageLoader
import coil3.PlatformContext
import coil3.SingletonImageLoader
import coil3.disk.DiskCache
import coil3.memory.MemoryCache
import coil3.network.okhttp.OkHttpNetworkFetcherFactory
import coil3.request.crossfade
import myzxapp2.music_editor.data.AppSettingsStore
import myzxapp2.music_editor.data.OnlineTagSearch
import myzxapp2.music_editor.util.CrashHandler
import myzxapp2.music_editor.util.LogWriter
import myzxapp2.music_editor.util.Strs
import okio.Path.Companion.toOkioPath

/**
 * ============================================================================
 * 应用入口 —— 第三方库初始化
 * ============================================================================
 *
 * 唯一职责：配置 Coil 3 的全局 [ImageLoader]。
 *
 * 【为什么用 Coil 而不是 Glide】
 *   Coil 3 是专为 Kotlin/Compose 设计的图片加载库：
 *   - 原生协程 + 生命周期感知，Compose 里一行 AsyncImage 即可；
 *   - 体积远小于 Glide，不再依赖注解处理器；
 *   - 官方提供 OkHttpNetworkFetcherFactory，可直接注入项目里的
 *     [OnlineTagSearch.client]，让图片下载与接口请求共用同一连接池。
 *   这正是本应用的场景（联网匹配标签 + 缩略图预览）。
 *
 * 【实现方式】
 *   实现 [SingletonImageLoader.Factory]，Coil 会在首次用到 ImageLoader 时
 *   回调 [newImageLoader]；无需在 Manifest 里注册任何额外类。
 *
 * 【为什么是 open】曾被第三方"分身/平行空间"框架（注入 np.log.NPCrashApplication
 *   继承本类）触发 `java.lang.VerifyError: Superclass MusicApplication is
 *   declared final` 而启动即闪退。Kotlin 的 class 默认 final，加 open 零成本规避。
 */
open class MusicApplication : Application(), SingletonImageLoader.Factory {

    /**
     * 进程启动最先执行的回调。
     * 这里初始化设置存储（读盘恢复主题/列表偏好等），
     * 必须早于任何 Compose 界面读取设置，否则首帧会闪一下默认值。
     */
    override fun onCreate() {
        super.onCreate()
        AppSettingsStore.init(this)
        // 数据层取资源字符串用（异常消息 / Snackbar 文案）
        Strs.init(this)
        // HTML 日志：全局写 /sdcard/Download/zxapp_music/music_editor_log.html
        LogWriter.init(this)
        LogWriter.log("APP", "进程启动，日志文件：${LogWriter.historyFilePath()}")
        // 全局未捕获异常 → 崩溃报告页（独立进程 :crash），须在日志初始化之后
        CrashHandler.init(this)
    }


    /**
     * 构建全局 ImageLoader。
     *
     * @param context 平台上下文（Coil 3 的跨平台抽象）
     */
    override fun newImageLoader(context: PlatformContext): ImageLoader {
        return ImageLoader.Builder(context)
        
            // ---- 网络引擎：复用项目的 OkHttpClient ----
            // 与 iTunes 接口请求共享连接池 / DNS 缓存 / 超时配置，
            // 搜索结果里十几张缩略图并发加载时不会额外开一套线程池。
            .components {
                add(OkHttpNetworkFetcherFactory(callFactory = { OnlineTagSearch.client }))
            }
            // ---- 内存缓存：按可用内存的 25% 上限（Coil 默认策略） ----
            .memoryCache {
                MemoryCache.Builder()
                    .maxSizePercent(context, 0.25)
                    .build()
            }
            // ---- 磁盘缓存：2% 可用空间，存已下载的封面（Coil 3 用 okio Path） ----
            .diskCache {
                DiskCache.Builder()
                    .directory(context.cacheDir.resolve("image_cache").toOkioPath())
                    .maxSizePercent(0.02)
                    .build()
            }
            // ---- 淡入过渡：图片加载完成时 150ms 淡入，避免"闪一下"的生硬感 ----
            .crossfade(150)
            .build()
            
    }
}