# ===========================================================================
# jaudiotagger 在 Android 上的 R8 / ProGuard 规则
# ===========================================================================
# 背景：jaudiotagger 是跨平台库，内部保留了桌面 JVM 的实现
# （org.jaudiotagger.tag.images.StandardArtwork 用 AWT/ImageIO 处理图片）。
# 这些桌面类在 Android 上不存在，但对应代码路径我们永远不会走到
# （Android 端使用 AndroidArtwork 处理封面），因此只需要静默警告，
# 让 R8 正常完成收集与裁剪。
#
# 若不声明，R8 会报：
#   ERROR: Missing class java.awt.image.BufferedImage
#   Missing class javax.imageio.ImageIO
#   Missing class javax.imageio.stream.ImageInputStream
-dontwarn java.awt.**
-dontwarn javax.imageio.**
-dontwarn javax.swing.**
-dontwarn sun.misc.**

# ---------------------------------------------------------------------------
# jaudiotagger 通过反射按格式名加载各类 Tag / AudioFileReader，
# 也通过 ServiceLoader 机制发现实现，必须保留类名与结构，
# 否则裁剪后读取/写入标签会抛 ClassNotFoundException。
# ---------------------------------------------------------------------------
-keep class org.jaudiotagger.** { *; }
-keepclassmembers class org.jaudiotagger.** { *; }
-dontwarn org.jaudiotagger.**

# 库内部依赖的 Apache Commons 部分类
-dontwarn org.apache.commons.**

# ---------------------------------------------------------------------------
# jcodec：jaudiotagger 解析 M4A/MP4 容器时**大量通过反射**构造 jcodec 的 Box 类
# （FileTypeBox、Header 等）。R8 裁剪/混淆掉它们的构造器后运行时会抛：
#   java.lang.NoSuchMethodException:
#     org.jcodec.containers.mp4.boxes.FileTypeBox.<init> [class ...boxes.Header]
# 表现就是所有 .m4a/.mp4 文件「无法解析该文件的内嵌标签」且读不到封面。
# 因此必须完整保留 jcodec 的类与成员。
# ---------------------------------------------------------------------------
-keep class org.jcodec.** { *; }
-keepclassmembers class org.jcodec.** { *; }
-dontwarn org.jcodec.**
-dontwarn org.slf4j.**

# 我们实际使用的封面读写入口（Android 图片实现）
-keep class org.jaudiotagger.tag.images.AndroidArtwork { *; }
-keep class org.jaudiotagger.tag.images.ArtworkFactory { *; }

# ---------------------------------------------------------------------------
# OkHttp / Okio：反射读取平台信息、TLS 实现等，官方推荐保留
# ---------------------------------------------------------------------------
-dontwarn okhttp3.**
-dontwarn okio.**
-dontwarn org.conscrypt.**
-dontwarn org.bouncycastle.**
-dontwarn org.openjsse.**
-keep class okhttp3.internal.platform.** { *; }
-keep class okio.** { *; }

# ---------------------------------------------------------------------------
# Coil 3：图片解码器、网络 fetcher 通过 ServiceLoader / 反射发现，
# 裁剪后会导致 AsyncImage 加载不出图片（表现为一直空白）
# ---------------------------------------------------------------------------
-keep class coil3.** { *; }
-keepclassmembers class coil3.** { *; }
-dontwarn coil3.**

# ---------------------------------------------------------------------------
# 常规：保留元信息便于定位线上崩溃堆栈
# ---------------------------------------------------------------------------
-keepattributes SourceFile,LineNumberTable
-renamesourcefileattribute SourceFile

# 保留注解 / 内部类等元信息（Compose、协程、反射都会用到）
-keepattributes *Annotation*, InnerClasses, EnclosingMethod, Signature