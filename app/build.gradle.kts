import java.time.LocalDateTime
import java.time.ZoneOffset
import java.time.format.DateTimeFormatter

// 插件
plugins {
    alias(libs.plugins.android.application)
    alias(libs.plugins.kotlin.compose)
}

android {
    // 应用命名空间（唯一标识）
    namespace = "myzxapp2.music_editor"
    // 编译SDK版本（Android 17）
    compileSdk = 37
    // 构建工具版本
    buildToolsVersion = "37"

    defaultConfig {
        // 应用包名
        applicationId = "myzxapp2.music_editor"
        // 最低支持版本（API 36）
        minSdk = 36
        // 目标SDK（Android 17）
        targetSdk = 37
        
        // 禁用
        multiDexEnabled = false

        // 构建时间（配置阶段取一次，同一次构建内 versionCode / versionName 一致）
        val buildTime = LocalDateTime.now()

        // 版本号：纪元分钟数，每分钟唯一、单调递增，且在 Android 上限 2100000000 内
        versionCode = (buildTime.toEpochSecond(ZoneOffset.UTC) / 60).toInt()

        // 版本名：1.0_ + 构建时间（到秒）
        versionName = "1129beta_${buildTime.format(DateTimeFormatter.ofPattern("yyyyMMdd_HHmmss"))}"

        // 测试运行器
        testInstrumentationRunner = "androidx.test.runner.AndroidJUnitRunner"
    }

    // 构建特性
    buildFeatures {
        // 启用 Compose
        compose = true
    }

    // Java编译选项
    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }

    // Kotlin编译选项
    kotlin {
        compilerOptions {
            jvmTarget.set(org.jetbrains.kotlin.gradle.dsl.JvmTarget.fromTarget("17"))
        }
    }

    signingConfigs {
        // 创建 Release 签名配置
        create("release") {
            // Keystore 文件路径（模块根目录下）
            storeFile = file("zxapp.keystore")
            // Keystore 密码
            storePassword = "111515"
            // 密钥别名
            keyAlias = "zxapp"
            // 密钥密码
            keyPassword = "111515"
            // 禁用 V1 签名（JAR 签名，安全性较低）
            enableV1Signing = false
            // 启用 V2 签名（APK 签名方案 v2，Android 7.0+）
            enableV2Signing = false
            // 启用 V3 签名（APK 签名方案 v3，Android 9.0+）
            enableV3Signing = true
            // 启用 V4 签名（APK 签名方案 v4，Android 11+）
            enableV4Signing = true
        }
    }

    // 构建类型
    buildTypes {
        debug {
            isMinifyEnabled = false
            isShrinkResources = false
            isDebuggable = false
            signingConfig = signingConfigs.getByName("release")
        }
        release {
            isMinifyEnabled = true
            isShrinkResources = true
            signingConfig = signingConfigs.getByName("release")
            proguardFiles(
                getDefaultProguardFile("proguard-android-optimize.txt"),
                "proguard-rules.pro"
            )
        }
    }

    // APK 输出文件名：项目名-版本号-时间戳.APK
    androidComponents {
        onVariants(selector().all()) { variant ->
            variant.outputs.forEach { output ->
                val formatter = DateTimeFormatter.ofPattern("yyyy-MM-dd_HH_mm_ss")
                val formattedDateTime = LocalDateTime.now().format(formatter)
                val apkName = "${project.name}-${defaultConfig.versionCode}-$formattedDateTime.APK"
                output.outputFileName.set(apkName)
            }
        }
    }
}

// 依赖库
dependencies {
    implementation(libs.androidx.core.ktx)
    implementation(libs.androidx.lifecycle.runtime.ktx)
    implementation(libs.androidx.activity.compose)
    implementation(platform(libs.androidx.compose.bom))
    implementation(libs.androidx.ui)
    implementation(libs.androidx.ui.graphics)
    implementation(libs.androidx.ui.tooling.preview)
    implementation(libs.androidx.material3)
    // 扩展图标（音乐/专辑/保存等）
    implementation(libs.androidx.material.icons.extended)
    // Compose 导航：列表页与编辑页之间的共享转场
    implementation(libs.androidx.navigation.compose)
    // ViewModel 的 Compose 集成
    implementation(libs.androidx.lifecycle.viewmodel.compose)
    // 生命周期感知的 StateFlow 收集（collectAsStateWithLifecycle）
    implementation(libs.androidx.lifecycle.runtime.compose)
    // 协程：后台扫描文件与读写标签
    implementation(libs.kotlinx.coroutines.android)
    // 底层音频标签库（直接读写文件内标签）
    implementation(libs.mt.data.files.provider)
    implementation(libs.jaudiotagger)
    // OkHttp：所有网络请求（在线标签搜索、封面下载）统一走它
    implementation(libs.okhttp)
    // Coil 3：Compose 原生图片加载（在线封面预览、缓存）
    implementation(libs.coil.compose)
    // Coil 的 OkHttp 网络引擎：图片下载复用同一个 OkHttpClient
    implementation(libs.coil.network.okhttp)
    debugImplementation(libs.androidx.ui.tooling)
    debugImplementation(libs.androidx.ui.test.manifest)
}