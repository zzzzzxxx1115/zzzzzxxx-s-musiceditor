import java.time.LocalDateTime
import java.time.ZoneOffset
import java.time.format.DateTimeFormatter

// =====================================================================
// 模块级构建脚本（app 模块）
// 作用：定义应用的编译参数、版本信息、签名配置、构建类型以及依赖库。
// =====================================================================

// 插件声明
plugins {
// Android 应用插件：用于构建 APK / AAB 安装包
alias(libs.plugins.android.application)
// Kotlin Compose 编译器插件：Kotlin 2.0+ 起 Compose 编译器已合并进 Kotlin 工程，需单独声明
alias(libs.plugins.kotlin.compose)
}

android {
// 命名空间：用于生成 R 类和 BuildConfig 类的包名，同时也是代码的顶层包路径
// 注意：与 applicationId 不同，namespace 只影响源码，不影响安装到设备上的应用标识
namespace = "myzxapp2.music_editor"

// 编译 SDK 版本：编译时使用的 Android 平台 API 版本（这里为 Android 17，即 API 37）
// 只决定编译期可用的 API，不决定运行时行为；需高于代码中使用的所有 API 的最低版本
compileSdk = 37

// 构建工具版本：aapt2、d8、zipalign 等构建工具的版本号
// 通常与 compileSdk 对应，保持一致可避免兼容性问题
buildToolsVersion = "37"

defaultConfig {
// 应用唯一标识（包名）：安装到设备后系统以此区分不同应用
// 一旦发布到应用商店便不宜修改，否则会被视为另一个应用
applicationId = "myzxapp2.music_editor"

// 最低支持系统版本（minSdk = 31，即 Android 12）
// 低于此版本的设备无法安装该应用
// 选择 31 的原因：动态取色（Material You）与 RenderEffect（模糊等图形效果）需要 Android 12 及以上
minSdk = 31

// 目标系统版本（targetSdk = 37，即 Android 17）
// 告诉系统本应用按哪个版本的行为规范运行；过低会触发系统的兼容模式，
// 且应用商店通常要求新应用/更新至近期的 targetSdk
targetSdk = 37

// 是否启用 MultiDex（多 Dex 分包）
// 当方法数超过 65536 时才需要开启；本项目规模较小，关闭即可
multiDexEnabled = false

// 构建时间：在 Gradle 配置阶段取一次当前时间
// 取一次而非多次调用，可保证同一次构建中 versionCode 与 versionName 使用的时间完全一致
val buildTime = LocalDateTime.now()

// 版本号 versionCode：系统用于判断新旧版本的整数，数值越大代表版本越新
// 计算方式：自 1970-01-01 00:00:00 UTC 起的分钟数（纪元分钟数）
// - 每分钟唯一、单调递增，保证每次构建都能覆盖安装
// - Android 限制 versionCode 上限为 2100000000，当前纪元分钟数约为 3 亿级，远未超限
// 注意：同一分钟内多次构建会得到相同的 versionCode
versionCode = (buildTime.toEpochSecond(ZoneOffset.UTC) / 60).toInt()

// 版本名 versionName：面向用户展示的版本字符串
// 格式："1.0beta_" + 构建时间（精确到秒），例如 1.0beta_20261129_143005
// beta 标识表示测试版；时间戳便于区分每次构建的产物
versionName = "1.1_beta_${buildTime.format(DateTimeFormatter.ofPattern("yyyyMMdd_HHmmss"))}"

// 仪器化测试运行器：执行 androidTest 目录下设备端测试时使用的入口类
// 使用 AndroidX 提供的标准运行器即可
testInstrumentationRunner = "androidx.test.runner.AndroidJUnitRunner"
}

// 构建功能开关
buildFeatures {
// 启用 Jetpack Compose：开启后才能使用 @Composable 等 Compose 相关 API 与代码生成
compose = true
}

// Java 编译选项：指定 Java 源码的语言级别与生成字节码的目标版本
compileOptions {
// 源码兼容性：按 Java 17 语法解析源码
sourceCompatibility = JavaVersion.VERSION_17
// 目标兼容性：生成的字节码适配 Java 17 运行环境
targetCompatibility = JavaVersion.VERSION_17
}

// Kotlin 编译选项
kotlin {
compilerOptions {
// JVM 字节码目标版本，需与上面的 Java 版本保持一致，否则 Kotlin 与 Java 混编时可能报错
jvmTarget.set(org.jetbrains.kotlin.gradle.dsl.JvmTarget.fromTarget("17"))
}
}

// 签名配置：定义用于对 APK 进行数字签名的密钥信息
// 只有经过签名的 APK 才能安装到设备上
signingConfigs {
// 创建名为 "release" 的签名配置，供 release 及 debug 构建类型引用
create("release") {
// 密钥库（keystore）文件路径，相对于模块根目录
// 注意：密钥库文件属于敏感资产，不应提交到公开的代码仓库
storeFile = file("zxapp.keystore")

// 密钥库的访问密码
// 注意：此处为明文写入构建脚本，存在泄露风险。建议改为从 local.properties
// 或环境变量中读取，避免密码随代码一起提交
storePassword = "111515"

// 密钥别名：密钥库中具体某一把密钥的名称
keyAlias = "zxapp"

// 密钥密码：访问该别名对应私钥的密码
// 同样存在明文风险，建议与 storePassword 一样externalize
keyPassword = "111515"

// 是否启用 V1 签名（JAR 签名方案）
// 设为 false：V1 方案安全性较低，且仅为兼容 Android 7.0 之前的系统
enableV1Signing = false

// 是否启用 V2 签名（APK 签名方案 v2，Android 7.0 及以上）
// 设为 false：本项目 minSdk 为 31，V3 及以上方案已完全覆盖，无需 V2
enableV2Signing = false

// 是否启用 V3 签名（APK 签名方案 v3，Android 9.0 及以上）
// 支持密钥轮换（key rotation），是当前主流的签名方案
enableV3Signing = true

// 是否启用 V4 签名（APK 签名方案 v4，Android 11 及以上）
// 生成独立的 .idsig 文件，用于增量安装（ADB 等场景），不影响 APK 本身
enableV4Signing = true
}
}

// 构建类型：区分调试版与发布版的不同编译策略
buildTypes {
// 调试版本（debug）
debug {
// 是否开启代码混淆与压缩：调试版关闭，便于断点调试与定位问题
isMinifyEnabled = false
// 是否移除未使用的资源：调试版关闭，加快构建速度
isShrinkResources = false
// 是否可调试：设为 false 表示即使使用 debug 构建也不允许调试器附加
// 注意：一般 debug 构建应为 true，此处设为 false 会导致无法通过 Android Studio 直接调试，请按需修改
isDebuggable = false
// 调试版同样使用上面定义的 release 签名，便于与正式版使用同一密钥
signingConfig = signingConfigs.getByName("release")
}

// 发布版本（release）
release {
// 开启代码混淆与优化（R8），减小 APK 体积并增加反编译难度
isMinifyEnabled = true
// 开启资源压缩，移除未被引用的资源文件，进一步减小体积
isShrinkResources = true
// 使用 release 签名配置进行签名
signingConfig = signingConfigs.getByName("release")
// 混淆规则文件：
// - proguard-android-optimize.txt：Android 官方推荐的通用混淆规则
// - proguard-rules.pro：项目自定义的混淆规则（如保留反射相关类）
proguardFiles(
getDefaultProguardFile("proguard-android-optimize.txt"),
"proguard-rules.pro"
)
}
}

// 自定义 APK 输出文件名
// 格式：项目名-版本号-时间戳.APK，例如 music_editor-20261129-2026-11-29_14_30_05.APK
androidComponents {
// 对所有构建变体（variant）生效
onVariants(selector().all()) { variant ->
// 遍历该变体下的所有输出产物（通常只有一个）
variant.outputs.forEach { output ->
// 时间戳格式：年-月-日_时_分_秒
val formatter = DateTimeFormatter.ofPattern("yyyy-MM-dd_HH_mm_ss")
// 取当前时间作为文件名的一部分，便于区分每次构建的产物
val formattedDateTime = LocalDateTime.now().format(formatter)
// 拼接最终文件名，versionCode 取自 defaultConfig
val apkName = "${project.name}-${defaultConfig.versionCode}-$formattedDateTime.APK"
// 设置输出文件名
output.outputFileName.set(apkName)
}
}
}
}

// 依赖库声明
// implementation：仅本模块可见的依赖，不会传递给依赖本模块的其他模块，编译速度更快
// debugImplementation：仅在 debug 构建中引入，不会打包进 release 版本
dependencies {
// ---- AndroidX 核心库 ----
// Kotlin 扩展函数集合，提供对 Android 框架 API 的 Kotlin 友好封装
implementation(libs.androidx.core.ktx)
// 启动屏
implementation(libs.androidx.core.splashscreen)
// 生命周期的 Kotlin 扩展，提供 lifecycleScope 等协程相关能力
implementation(libs.androidx.lifecycle.runtime.ktx)
// Activity 的 Compose 集成：提供 setContent 等入口，用于在 Activity 中承载 Compose 界面
implementation(libs.androidx.activity.compose)

// ---- Compose UI ----
// Compose BOM（物料清单）：统一管理所有 Compose 库的版本，避免各库版本不一致
// 引入 BOM 后，下方 Compose 库无需单独指定版本号
implementation(platform(libs.androidx.compose.bom))
// Compose 核心 UI 组件与布局系统
implementation(libs.androidx.ui)
// Compose 图形相关能力：画笔、颜色、路径等绘制 API
implementation(libs.androidx.ui.graphics)
// 组件预览支持：配合 @Preview 注解在 Android Studio 中预览界面，不影响运行时
implementation(libs.androidx.ui.tooling.preview)
// Material Design 3 组件库：按钮、卡片、导航栏等 M3 风格组件
implementation(libs.androidx.material3)
// 扩展图标集（音乐、专辑、保存等）：默认图标集仅包含少量图标，需要此库才能使用完整图标
implementation(libs.androidx.material.icons.extended)
// Compose 导航库：管理页面路由，本项目用于列表页与编辑页之间的共享元素转场
implementation(libs.androidx.navigation.compose)
// ViewModel 的 Compose 集成：在 Composable 中通过 viewModel() 获取 ViewModel 实例
implementation(libs.androidx.lifecycle.viewmodel.compose)
// 生命周期感知的 Flow 收集：collectAsStateWithLifecycle 可在页面不可见时自动暂停收集，节省资源
implementation(libs.androidx.lifecycle.runtime.compose)

// ---- 协程 ----
// Kotlin 协程的 Android 实现：用于后台扫描音频文件、读写标签等耗时操作，避免阻塞主线程
implementation(libs.kotlinx.coroutines.android)

// ---- 音频与文件处理 ----
// 文件内容提供者库：用于访问 Android 存储访问框架（SAF）中的文件，兼容分区存储
implementation(libs.mt.data.files.provider)
// 底层音频标签库：直接读写 MP3、FLAC 等音频文件内嵌的 ID3 等标签信息（标题、艺术家、专辑、封面等）
implementation(libs.jaudiotagger)

// ---- 网络与图片 ----
// OkHttp：统一的 HTTP 客户端，本项目所有网络请求（在线标签搜索、封面下载）均通过它发出
implementation(libs.okhttp)
// Coil 3 的 Compose 版本：在 Compose 中原生加载图片，支持在线封面预览与内存/磁盘缓存
implementation(libs.coil.compose)
// Coil 的 OkHttp 网络引擎：让图片下载复用上面的 OkHttpClient，避免维护两套网络配置
implementation(libs.coil.network.okhttp)

// ---- 仅调试构建使用的依赖 ----
// Compose 调试工具：提供 Layout Inspector 等调试支持，不会打包进 release 版本
debugImplementation(libs.androidx.ui.tooling)
// Compose UI 测试清单：为 Compose UI 测试注册必要的 Activity，仅用于测试环境
debugImplementation(libs.androidx.ui.test.manifest)
}