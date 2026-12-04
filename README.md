<div align="center">

<img src="app/src/main/res/drawable/icon.png" width="160" alt="朕的音乐" />

</div>

# 🎵 朕的音乐

> **一款 Android 音乐文件标签编辑器**
> 像文件管理器一样翻目录 · 批量编辑标签与封面 · 联网自动匹配

<div align="center">

![Platform](https://img.shields.io/badge/Platform-Android%2012%20--%2017-9cf4ff?style=for-the-badge)
![Min SDK](https://img.shields.io/badge/Min%20SDK-31-ff6b6b?style=for-the-badge)
![UI](https://img.shields.io/badge/UI-Jetpack%20Compose%20Material%20You-00c853?style=for-the-badge)
![Language](https://img.shields.io/badge/Language-Kotlin-7c4dff?style=for-the-badge)
![License](https://img.shields.io/badge/License-MIT-ffd54f?style=for-the-badge)

</div>

---

## ⚠️ 注意

本项目几乎是全qwen4max开发，代码可读性还是蛮高的，至少我是能看得懂的）
- **本项目在26.后为正式版，因为加入了更新检查模块**
- **最低SDK31，即 Android 12 及以上可安装**
- **20261201.才发现AI拼接歌词+对照中文用“/”链接气死我了**
- **26_20261201_121522以后不会再频繁更新，26_20261201_121522也许是最后一个版本**
- **注意，/sdcard/Download/zxapp_music/music_editor_log.html是个日志，用户可以随时访问**
---

## 📑 目录

- [⚠️ 注意](#⚠️-注意)
- [✨ 功能特性](#-功能特性)
- [🎼 支持的音乐格式](#-支持的音乐格式)
- [🧰 技术栈](#-技术栈)
- [🔑 权限说明](#-权限说明)
- [🏗️ 构建指南](#-构建指南)
- [🗂️ 项目结构](#-项目结构)
- [🤝 关于参考应用](#-关于参考应用)
- [✍️ 作者](#-作者)
- [📜 许可证](#-许可证)

---

## ✨ 功能特性

### 📁 目录浏览

- 🗂️ **文件管理器式浏览** —— 从 `/sdcard` 根目录逐层翻目录，只列直接子项（子文件夹 + 音频文件），启动快、空间感知清晰
- 📍 **滚动位置记忆** —— 列表滚动状态提到 Activity 级持有，去编辑页 / 设置页再回来自动停在原位置
- 🔤 **智能排序** —— 文件夹永远在前；中文按拼音（ICU Collator）、英文按字母、数字自然排序
- 🧠 **最近目录记忆** —— 翻页即持久化，下次启动直接跳回原位；目录被删自动回落存储根
- 👀 **目录实时监听** —— FileObserver 盯着当前目录，外部拷入 / 删除文件后列表自动静默刷新（diff 后只重解析变化条目，不闪屏不乱滚），回前台再静默 diff 一次双保险
- 🔍 **列表内搜索过滤** —— 顶栏搜索框按文件名 / 标题 / 艺术家 / 专辑即时过滤
- 👻 **隐藏文件开关** —— 以 `.` 开头的文件和目录也一并列出
- 🎚️ **快速滚动条** —— 侧边气泡标签（歌名首字 / 文件夹名首字），大目录秒定位
- 🏷️ **扩展名徽标** —— 音乐行右侧直接显示格式（MP3 / FLAC…），一眼分辨格式
- 🛡️ **权限引导** —— 缺「所有文件访问」权限时显示引导卡片，授权后自动恢复目录

### ✏️ 标签编辑

- 🏷️ **10 个字段** —— 标题 / 艺术家 / 专辑 / 专辑艺术家 / 年份 / 音轨号 / 碟号 / 流派 / 备注 / 歌词
- 🖼️ **内嵌封面三态** —— 查看当前封面 / 替换为本地图（JPEG 质量 92）/ 移除封面
- 🧹 **空字段即清除** —— 输入框留空保存 = 删除该标签（而不是写入空串）
- 🎤 **歌词专项处理** —— MP3 直写 USLT 帧（UTF-8，中文不乱码）；FLAC/OGG 走标准 LYRICS 字段，规避 jaudiotagger 静默吞写
- 🔄 **保存后自动回读** —— 界面与磁盘完全一致，并通知 MediaScanner 刷新系统媒体库
- 🗑️ **文件操作** —— 长按弹动作条：重命名 / 分享 / 删除（重名自动拦截，绝不静默覆盖）
- 📤 **分享文件** —— FileProvider 生成 `content://` 一次性授权 URI，可直接甩给其他应用
- 📥 **接收分享** —— 其他应用分享的音乐文件（`ACTION_SEND`）直接落地打开编辑页；`content://` 自动拷入缓存目录，编辑完返回时自动恢复"上次启动目录"，不会被困在缓存目录里

### 🌐 在线标签匹配

- 🧩 **多数据源合并搜索** —— `全部 / 网易云 / QQ音乐 / iTunes / MusicBrainz`，去重合并 + 来源徽标；FilterChip 切源即按上次关键词组重搜
- 🎯 **智能关键词回退** —— 标题+艺术家 → 专辑+艺术家 → 专辑名 → 文件名猜测；第一组命中即停，标签写错也能搜到
- ⚡ **点选即应用** —— 点选结果后封面 + 歌词并行下载，一次性填入；只覆盖有值的字段，音轨号自动写成 `当前/总数`
- 📝 **在线歌词** —— 网易云 / QQ 自动拉取 LRC，原文 + 译文按设置连接符逐行拼接（base64 返回自动兜底解码）
- 🚀 **进入编辑页自动搜** —— 打开编辑页即按现有标题 / 文件名猜测词发起匹配
- 🧭 **独立联网搜索页** —— 整页 LazyColumn 承载几十条结果，点选后直接对目标文件启动"封面+歌词"下载流水线，不依赖编辑页转场时序

### 🎛️ 体验细节

- 🌅 **启动屏** —— core-splashscreen，首批目录列完才收场，冷启动不白屏
- 💥 **崩溃报告** —— 全局 `CrashHandler` 捕获未处理异常，独立 `:crash` 进程渲染报告页（时间 / 线程 / 机型 / 异常链 / 堆栈），可一键分享，日志同时落盘；设置页「关于」卡片里的「报错」按钮可手动触发一次崩溃来验证报告页
- 🧩 **桌面小部件** —— 添加后显示应用图标，点击直达主界面
- 🌏 **中英双语** —— 全部文案走资源字符串（`values` / `values-en`）+ `localeConfig`，无硬编码
- 🔄 **更新检查** —— 进入设置页自动请求 GitHub Releases，显示「已最新 / 有新版 / 检查失败」三态；有新版时一键跳转 Releases 页下载
- 🎭 **形变卡片** —— Material3 Expressive 风格：设置卡片与「关于」卡片按下时圆角弹簧形变（24dp ↔ 12dp / 28dp ↔ 12dp），关于卡片顶部渐变 Banner 只跟随外壳上方两角变形
- 🎨 **Material You 动态取色** —— 跟随系统 / 浅色 / 深色即切即生效；全局弹簧动效（MotionScheme.expressive）
- 🌫️ **加载遮罩三选一** —— 半透明纱幕（默认）/ 高斯模糊（RenderEffect）/ 不遮罩

### 🚀 性能

- 📄 **分页加载可选** —— 「一次性加载全部」关掉后每批只解析 100 个，滑到底部自动续读，超大目录首屏秒开
- ⚡ **批量并发 IO** —— 8 条一批上屏 + 仓库内部 4 路并发 IO，最多每 200ms 刷新一次
- 🌊 **波浪进度条** —— 加载面板叠真实进度（done / total），确定性 / 不确定两种形态
- 🖼️ **封面低质量加载** —— 长边压到 256px 内 + RGB_565 采样解码，单图内存 ~4MB → ~128KB
- 🛟 **单文件容错** —— 损坏文件不拖垮目录加载，行内警告样式显示错误原因
- 🧼 **无内存缓存** —— 每次进目录重新解析，读到的永远是磁盘最新内容

---

## 🎼 支持的音乐格式

| 格式 | 读取 | 写入 | 说明 |
|------|:----:|:----:|------|
| 🎵 MP3 | ✔ | ✔ | ID3v1 / ID3v2.2-2.4，歌词走 USLT 帧 |
| 🎺 FLAC | ✔ | ✔ | VorbisComment + PICTURE 块 |
| 📦 M4A / M4B / M4R | ✔ | ✔ | **自研 Mp4TagReader / Mp4TagWriter**（绕开损坏的 jcodec，重建 ilst + 修正 chunk 偏移，mdat 原样拷贝不伤音频） |
| 🎶 OGG / OGA / Opus | ✔ | ✔ | VorbisComment / OpusTags |
| 🎹 WAV | ✔ | ✔ | 内嵌 ID3 chunk |
| 📻 WMA | ✔ | ✔ | ASF 标签 |
| 🎻 AIFF / AIF | ✔ | ✔ | 内嵌 ID3 |
| 💿 DSF | ✔ | ✔ | DSD 内嵌 ID3v2 |
| 🥁 APE / DFF | ✔（受限） | — | 只读或标签支持有限，读取失败走兜底提示，不崩溃 |

---

## 🧰 技术栈

| 类别 | 技术 |
|------|------|
| 💬 语言 | Kotlin 2.4.21 |
| 🖥️ UI | Jetpack Compose + Material3 1.5.0-alpha20（MaterialExpressiveTheme · 动态取色 · 弹簧动效） |
| 🏛️ 架构 | 单 Activity + Compose Screen / ViewModel；数据层 `object` 单例仓库 |
| 🏷️ 标签读写 | [jaudiotagger](https://github.com/JavaZOOM/jaudiotagger) 2.3.15（MP4 家族除外，自研解析器） |
| 🌍 网络 | OkHttp 4.12.0（单例 client · suspendCancellableCoroutine 桥接 · 协程取消同步 cancel） |
| 🖼️ 图片 | Coil 3.1.0（复用同一 OkHttpClient） |
| 🧵 异步 | Kotlin Coroutines（磁盘 IO 一律 `Dispatchers.IO`，绝不阻塞主线程） |
| 💾 存储 | SharedPreferences（设置 + 上次浏览目录位置） |
| 📦 其他 | core-splashscreen 1.0.1 · FileProvider · AppWidget · i18n |
| 🏗️ 构建 | Gradle Kotlin DSL + Version Catalog，AGP 9.4.1（release 开启 R8 混淆 + 资源压缩） |

---

## 🔑 权限说明

| 权限 | 用途 |
|------|------|
| `MANAGE_EXTERNAL_STORAGE` | 直接读写外部存储中的音频文件（核心能力，需用户在系统设置授予「所有文件访问权限」） |
| `INTERNET` | 在线标签搜索（网易云 / QQ / iTunes / MusicBrainz）与下载在线封面、歌词 |
| `READ_MEDIA_AUDIO` / `READ_EXTERNAL_STORAGE` | 媒体读取兜底（授权引导前的展示） |

---

## 🏗️ 构建指南

**构建要求**

- [ACS IDE](https://github.com/AndroidCSIDE/ACSIDE)（本项目使用的构建 IDE）
- JDK 17+
- Android SDK：compileSdk 37 / targetSdk 37 / minSdk 31，构建工具 37

> ⚠️ 构建前请把 `app/zxapp.keystore` 换成自己的签名库，并修改 `app/build.gradle.kts` 里的 `storePassword` / `keyPassword` / `keyAlias`；**强烈建议把这些值改从 `local.properties` 或环境变量读取，不要提交明文密码**。

**版本号说明**：`versionCode` 为纪元分钟数（单调递增、每分钟唯一），`versionName` 形如 `1.1_beta_yyyyMMdd_HHmmss`，同一构建内两者保持一致，APK 输出名带完整时间戳。

---

## 🗂️ 项目结构

```
app/src/main/kotlin/myzxapp2/music_editor/
├── MainActivity.kt              # 入口 Activity（启动屏、权限引导、返回键层级语义）
├── CrashReportActivity.kt       # 崩溃报告页（跑在独立 :crash 进程，可分享报告）
├── MusicApplication.kt          # Application：设置 / 资源 / 崩溃处理 / Coil 初始化
├── data/
│   ├── MusicFile.kt             # 音乐文件数据模型（EditableTag / SaveRequest 等）
│   ├── MusicRepository.kt       # 目录浏览 + 标签读 / 写 / 删 / 重命名（jaudiotagger）
│   ├── Mp4TagReader.kt          # 自研 MP4 标签读取器（绕开损坏的 jcodec）
│   ├── Mp4TagWriter.kt          # 自研 MP4 标签写入器（重建 ilst + 修正 chunk 偏移）
│   ├── OnlineTagSearch.kt       # 在线多源搜索 + 封面 / 歌词拉取（OkHttp）
│   ├── UpdateChecker.kt         # GitHub Releases 版本更新检查
│   └── AppSettings.kt           # 设置存储（Compose State + SharedPreferences）
├── ui/
│   ├── MusicViewModel.kt        # 状态中枢（目录监听 / 分页加载 / 在线搜索流水线）
│   ├── components/              # 通用组件（列表项、快速滚动条等）
│   ├── screens/                 # MusicList / TagEditor / OnlineSearch / Settings
│   └── theme/                   # Material You 主题（Color / Type / Theme）
├── widget/
│   └── AppLauncherWidgetProvider.kt  # 桌面启动器小部件
└── util/
    ├── CrashHandler.kt          # 全局未捕获异常处理
    ├── LogWriter.kt             # 日志落盘
    └── Strs.kt                  # 非 Composable 层读资源字符串（i18n）
```

---

## 🤝 关于参考应用

本项目最初以某开源「音乐标签」应用为交互参考进行复刻实现：目录浏览模型、字段编辑行为、在线搜索源的接口选择（网易云 / QQ 旧版公开 API、iTunes、MusicBrainz）、歌词原文+译文拼接规则等均对齐参考应用。

在实现过程中做了以下**有意为之的改进与差异**：

- 🎨 用 Compose + Material You 重写 UI（动态取色、深浅色即时切换、弹簧动效、启动屏）
- 📦 MP4 家族标签读写自研实现，修复了 jaudiotagger 在 Android 上依赖损坏导致 m4a 无法解析的问题
- 🎤 修复了参考应用中歌词字段写入被静默吞掉的问题
- ⚡ 列表加载改为 8 条一批上屏 + 4 路并发 IO + 可选分页（每批 100）+ 封面低质量采样解码
- 🔓 在线源去掉了需要 token / 加密签名的私有接口，只使用公开免签名接口
- 🧱 崩溃处理改为独立进程渲染报告页，避免同进程 kill 导致「崩了但什么都不显示」

---

## ✍️ 作者

- **作者**：zzzzzxxx1115 & qwen4max
- **本页面说明**：本 README 页面由 AI 100% 撰写（代码由作者维护）

---

## 📜 许可证

本项目基于 [MIT License](LICENSE) 开源 —— 保留所有权利。