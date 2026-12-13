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

本项目几乎是全qwen4max+qwen3.8flash开发，代码可读性还是蛮高的，至少我是能看得懂的）
- **本项目在26.后为正式版，因为加入了更新检查模块**
- **最低SDK31，即 Android 12 及以上可安装**
- **20261201.才发现AI拼接歌词+对照中文用“/”链接气死我了**
- **注意，/sdcard/Download/zxapp_music/music_editor_log.html是个日志，用户可以随时访问**
- **项目内置了MTDataFilesProvider，用户可以自己管理分享文件的残留**
---

## 📑 目录

- [⚠️ 注意](#⚠️-注意)
- [📖 使用流程](#-使用流程)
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

## 📖 使用流程

```
┌─────────────┐   ┌──────────────┐   ┌──────────────┐
│  启动 /sdcard │──▶│  逐层翻目录    │──▶│  点击音乐文件  │
│  根目录浏览   │   │  只列直接子项  │   │  进入标签编辑  │
└─────────────┘   └──────────────┘   └──────┬───────┘
                                        ┌──┴──┐
                                        ▼     ▼
                                  编辑标签   在线匹配
                                  ·10字段    ·多源搜索
                                  ·封面三态   ·一键填入
                                        │
                                        ▼
                                  保存写回文件
                                  ·commit落盘
                                  ·回读校验
                                  ·刷新媒体库
```

---

## ✨ 功能特性

### 📁 目录浏览

- 🗂️ **文件管理器式浏览** —— 不递归扫描全盘，从 `/sdcard` 根目录逐层翻目录，每层只列直接子项（子文件夹 + 音频文件）；启动只 `listFiles` 一层不遍历全盘，毫秒级出列表
- 📍 **滚动位置记忆** —— 列表滚动状态提到 Activity 级持有，去编辑页 / 设置页再回来自动停在原位置（LazyListState 实例跨页面存活）
- 🔤 **智能排序** —— 文件夹永远排在音频文件前面；同类按名称排序，中文按拼音（ICU `Collator.getInstance(Locale.CHINA)`，PRIMARY 强度）、英文按字母、数字自然排序（「歌2」排在「歌10」前）
- 🧠 **最近目录记忆** —— 每次翻目录立即把路径写进 `music_browser` prefs（「翻页面自动保存」），下次启动直接跳回；记住的目录被删或越界时自动回落存储根
- 👀 **目录实时监听** —— `FileObserver` 盯着当前目录（CREATE / DELETE / MOVED_TO / CLOSE_WRITE / MODIFY 等），外部拷入 / 删除文件后 600ms 防抖触发静默刷新：重列目录 → 与当前列表 diff 路径集合 + size/lastModified → 未变条目原位复用旧解析结果（列表不闪、滚动不乱），仅新增/变化文件重新解析；FUSE 存储上 inotify 偶发漏事件，回前台再静默 diff 一次双保险
- 🔍 **列表内搜索过滤** —— 顶栏搜索框按文件名 / 标题 / 艺术家 / 专辑即时过滤（文件夹按名称匹配，音频按四字段匹配），只影响显示不影响磁盘
- 👻 **隐藏文件开关** —— 以 `.` 开头的文件和目录也一并列出（默认隐藏，对齐 Linux 惯例）
- 🎴 **专辑模式** —— 设置里一键切换 `LazyVerticalStaggeredGrid` 瀑布流卡片展示（封面为主、卡片式），列数 2–4 三档滑动调节（吸附），持久化到 SharedPreferences；普通列表 / 专辑模式随时切换
- 🌫️ **半透明顶栏** —— 设置里可开关顶栏半透明效果（`surfaceContainer` 82% 透明度）；高斯模糊顶栏因 `Modifier.hierarchyBackground` 与 minSdk 冲突未做，只提供半透明
- 🎚️ **快速滚动条** —— 侧边气泡标签（歌名首字 / 文件夹名首字，中文取首字、英文取首字母大写），轨道让开半透明顶栏高度，大目录秒定位
- 🏷️ **扩展名徽标** —— 音乐行右侧直接显示格式（MP3 / FLAC…）替代警告感叹号，一眼分辨格式
- 🛡️ **权限引导** —— 缺「所有文件访问」权限时显示引导卡片，授权返回后自动恢复上次浏览目录

### ✏️ 标签编辑

- 🏷️ **10 个字段** —— 标题 / 艺术家 / 专辑 / 专辑艺术家 / 年份 / 音轨号 / 碟号 / 流派 / 备注 / 歌词
- 🖼️ **内嵌封面三态** —— 查看当前封面 / 替换为本地图（统一压缩 JPEG 质量 92，控制文件体积）/ 移除封面；替换时先删旧图避免多图并存
- 🧹 **空字段即清除** —— 输入框留空保存 = 删除该标签（`deleteField`），而不是写入空串
- 🎤 **歌词专项处理** —— ID3v2 系（MP3）直接写 USLT 帧（`FrameBodyUSLT` UTF-8 编码 + 语言 eng，中文不乱码）；FLAC/OGG/VorbisComment 系走标准 LYRICS 字段，规避 jaudiotagger 在部分实现的 `KeyNotFoundException` 静默吞写（「其他字段都保存了，唯独歌词永远存不上」的坑）
- 🔄 **保存后自动回读** —— `commit()` 落盘后重新读取文件，界面与磁盘完全一致；并通知 `MediaScannerConnection` 刷新系统媒体库，其他播放器同步
- 🗑️ **文件操作** —— 长按弹底部动作条：重命名 / 分享 / 删除；重命名目标名已存在直接拒绝（绝不静默覆盖），成功后原地替换该条目并重新解析标签
- 📤 **分享文件** —— `FileProvider` 生成 `content://` 一次性授权 URI（直接传 `file://` 在 Android 7+ 会抛异常），可直接甩给其他应用
- 📥 **接收分享** —— 其他应用分享的音乐文件（`ACTION_SEND` + `EXTRA_STREAM`）直接落地打开编辑页；`content://` 先 `takePersistableUriPermission` 再拷入 `cacheDir/shared_incoming`（同名加时间戳防覆盖），`file://` 直接取路径；扩展名不在支持列表且 mimeType 非 `audio/*` 时静默跳过；从编辑页返回时若当前目录是分享缓存目录则 `finish + 重启 Activity`（携带 `restore_dir`），自动恢复"上次启动目录"，用户不会被困在缓存目录里

### 🌐 在线标签匹配

- 🧩 **多数据源合并搜索** —— `全部 / 网易云 / QQ音乐 / iTunes / MusicBrainz` 五选一（FilterChip），「全部」依次查询四源并按「标题+艺术家+专辑」归一化去重，结果标注来源徽标；切数据源即按上次关键词组立即重搜
- 🎯 **智能关键词回退** —— 标题+艺术家 → 专辑+艺术家 → 专辑名 → 文件名猜测（自动去掉开头的音轨序号如「02.」「01-」，下划线换空格）；第一组命中即停，标签写错也能搜到
- ⚡ **点选即应用** —— 点选结果后封面 + 歌词在 ViewModel 作用域**并行下载**（`async`），全部完成后一次性填入表单；只覆盖有值的字段（`ifBlank` 保留原值），音轨号自动写成 `当前/总数`、碟号写成 `当前/总数碟`
- 📝 **在线歌词** —— 网易云 / QQ 结果自动拉取 LRC（网易 `/api/song/lyric`、QQ `fcg_query_lyric_new`），原文 + 译文按设置连接符（默认 ` / `）逐行按时间戳拼接；QQ 返回 base64 时自动兜底解码（`nobase64=1` 优先）
- 🚀 **进入编辑页自动搜** —— 打开编辑页即按现有标题 / 文件名猜测词自动发起一次匹配，无需手动输入
- 🧭 **独立联网搜索页** —— 整页 LazyColumn 承载几十条结果（相比编辑页内嵌小行信息更全），点选后直接对目标文件启动"封面+歌词"下载流水线，不依赖编辑页转场时序（修复了 pop 转场期间协程被取消导致歌词永远填不进的 bug）

### 🎛️ 体验细节

- 🌅 **启动屏** —— `core-splashscreen` 1.0.1，`setKeepOnScreenCondition` 等首批目录列完才收场（初始 `Loading(0,0)` 期间保持），冷启动不白屏
- 💥 **崩溃报告** —— 全局 `CrashHandler`（`Thread.UncaughtExceptionHandler`）捕获未处理异常：收集时间 / 线程 / 机型 / 系统版本 / 异常类型 / 消息 / 完整堆栈 / cause 链 → 落 HTML 日志 + 内部文件 `last_crash.txt` 双保险 → 跳独立 `:crash` 进程的报告页（同进程主线程 Looper 已死，Activity 永远创建不出来，必须分进程）→ 可一键分享纯文本报告；`AtomicBoolean` 防崩溃页自身异常无限循环；设置页「关于」卡片里的「报错」按钮可手动触发一次崩溃来验证报告页
- 🧩 **桌面小部件** —— `AppLauncherWidgetProvider`（`APPWIDGET_UPDATE` 广播），添加后显示应用图标，`PendingIntent`（`FLAG_IMMUTABLE`，Android 12+ 要求）点击直达主界面
- 🌏 **中英双语** —— 全部文案走资源字符串（`values` + `values-en`）+ `localeConfig`，Compose 侧 `stringResource()`、数据层经 `Strs` 工具取（拿不到 Composable 上下文时），无硬编码中文
- 🔄 **更新检查** —— 进入设置页自动请求 GitHub `releases/latest`（prerelease 时回退 `releases?per_page=1`），复用 OkHttp 单例；显示「检查中 / 已最新 / 有新版（附发布日期）/ 检查失败」三态；版本比较先比点分版本号（1.2 > 1.1）再比构建时间戳（`yyyyMMdd_HHmmss` 等宽字典序即数值序），取不到时间戳保守判定已最新避免误报；有新版时一键跳转 Releases 页（`LatestRelease` 不携带 APK 直链，下载一律走 release 页面）
- 🎭 **形变卡片** —— Material3 Expressive 风格 `MorphCard`：设置卡片与「关于」卡片按下时圆角弹簧形变（24dp ↔ 12dp / 关于卡片 28dp ↔ 12dp，`animateDpAsState` + `spring`），关于卡片顶部渐变 Banner（primaryContainer → tertiaryContainer）只跟随外壳上方两角变形、下方两角保持直角
- 🎨 **Material You 动态取色** —— `dynamicDarkColorScheme` / `dynamicLightColorScheme` 取系统壁纸色（minSdk 31+ 无条件可用）；深浅色由设置决定（跟随系统 / 浅色 / 深色），`mutableStateOf` 驱动即切即生效无需重启；全局弹簧动效（`MotionScheme.expressive`）
- 🌫️ **加载遮罩三选一** —— 半透明纱幕（纯色 `surface.copy(alpha)`，GPU 开销≈0，默认）/ 高斯模糊（`RenderEffect` 实时模糊，好看但大目录滑动掉帧）/ 不遮罩（仅中间加载面板）

### 🚀 性能

- 📄 **分页加载可选** —— 「一次性加载全部」关掉后每批只解析 100 个（`PAGE_SIZE`），列表滑到最底部自动续读下一批（`loadMoreMusic`），超大目录首屏秒开；「还有更多」标记实时重算
- ⚡ **批量并发 IO** —— 列表加载按 8 条一批上屏（仓库内部 `chunked(4)` 4 路并发 IO），最多每 200ms 刷新一次（时间节流），大目录不卡顿
- 🌊 **波浪进度条** —— 加载面板叠真实进度（`LinearWavyProgressIndicator`，done / total 驱动），确定性 / 不确定两种形态
- 🖼️ **封面双档解码** —— 列表封面长边压到 256px 内 + RGB_565 采样解码（两步解码法：先 `inJustDecodeBounds` 读宽高算 2 的幂采样率，单图内存 ~4MB → ~128KB）；编辑页打开时自动改按原始分辨率解码（`readFullArtwork`，ARGB_8888 不采样），封面预览不失真
- 🛟 **单文件容错** —— 任何解析异常都不外抛，错误信息记进 `MusicFile.readError`，该行以警告样式显示（文件名兜底），单个损坏文件不拖垮整个目录加载
- 🧼 **无内存缓存** —— 每次进目录都重新解析（标签缓存已按作者要求移除），保证读到的一定是磁盘最新内容

---

## 🎼 支持的音乐格式

| 格式 | 读取 | 写入 | 标签体系 | 说明 |
|------|:----:|:----:|------|------|
| 🎵 MP3 | ✔ | ✔ | ID3v1 / ID3v2.2-2.4 | 歌词直写 USLT 帧（UTF-8） |
| 🎺 FLAC | ✔ | ✔ | VorbisComment + PICTURE 块 | |
| 📦 M4A / M4B / M4R | ✔ | ✔ | **自研 Mp4TagReader / Mp4TagWriter** | jaudiotagger 的 jcodec 依赖损坏（`NoSuchMethodException: FileTypeBox.<init>`），自研解析器重建 ilst + 修正 stco/co64 chunk 偏移，mdat 原样拷贝不伤音频 |
| 🎶 OGG / OGA / Opus | ✔ | ✔ | VorbisComment / OpusTags | |
| 🎹 WAV | ✔ | ✔ | 内嵌 ID3 chunk | 裸 WAV 首次写标签自动创建默认 tag |
| 📻 WMA | ✔ | ✔ | ASF 标签 | |
| 🎻 AIFF / AIF | ✔ | ✔ | 内嵌 ID3 | |
| 💿 DSF | ✔ | ✔ | DSD 内嵌 ID3v2 | |
| 🥁 APE / DFF | ✔（受限） | — | — | 只读或标签支持有限，读取失败走兜底提示，不崩溃 |

扩展名白名单（`SUPPORTED_EXTENSIONS`）：`mp3 / flac / m4a / m4b / m4r / ogg / oga / opus / wav / wma / ape / dsf / dff / aif / aiff` 共 15 种，判断时统一转小写避免大小写混杂漏判。

---

## 🧰 技术栈

| 类别 | 技术 | 版本 | 用途说明 |
|------|------|------|------|
| 💬 语言 | Kotlin | 2.4.21 | JVM target 17 |
| 🖥️ UI | Jetpack Compose + Material3 | BOM 2026.06.00 · Material3 1.5.0-alpha20 | `MaterialExpressiveTheme`（显式固定 alpha 版以使用 Expressive API）· 动态取色 · 弹簧动效 |
| 🏛️ 架构 | 单 Activity + Compose | Navigation Compose 2.9.5 | 列表 / 编辑 / 搜索 / 设置四页路由；水平滑动 + 缩放 + 淡入淡出组合转场（进入 380ms / 退出 300ms，FastOutSlowInEasing） |
| 🏷️ 标签读写 | [jaudiotagger](https://github.com/JavaZOOM/jaudiotagger) | 2.3.15 | MP4 家族除外（自研解析器） |
| 🌍 网络 | OkHttp | 4.12.0 | 单例 client（连接池 / 线程池复用）· `suspendCancellableCoroutine` 桥接 enqueue 回调 · 协程取消时同步 `cancel()` 请求 · Coil 复用同一 client |
| 🖼️ 图片 | Coil 3 | 3.1.0 | Compose 原生图片加载，网络引擎复用项目 OkHttpClient |
| 🧵 异步 | Kotlin Coroutines | 1.10.2 | 磁盘 IO 一律 `Dispatchers.IO`，绝不阻塞主线程 |
| 💾 存储 | SharedPreferences | — | `app_settings`（设置项）+ `music_browser`（上次浏览目录）双文件 |
| 📦 其他 | core-splashscreen 1.0.1 · FileProvider · AppWidget · i18n（localeConfig） | — | |
| 🏗️ 构建 | Gradle Kotlin DSL + Version Catalog | AGP 9.4.1 | release 开启 R8 混淆 + 资源压缩；签名 V3/V4 方案 |

---

## 🔑 权限说明

| 权限 | 用途 | 获取方式 |
|------|------|------|
| `MANAGE_EXTERNAL_STORAGE` | 直接读写外部存储中的音频文件（应用的核心能力） | 需用户在系统设置里授予「所有文件访问权限」，应用内引导卡片跳转 |
| `INTERNET` | 在线标签搜索（网易云 / QQ / iTunes / MusicBrainz）与下载在线封面、歌词、更新检查 | 普通权限，安装时自动授予 |
| `READ_MEDIA_AUDIO` | 媒体读取兜底（授权引导前的展示） | 安装时自动授予 |
| `READ_EXTERNAL_STORAGE` | 旧版本通用存储读取兜底（Android 13+ 被 READ_MEDIA_AUDIO 替代） | 安装时自动授予 |

---

## 🏗️ 构建指南

**构建要求**

- [ACS IDE](https://github.com/AndroidCSIDE/ACSIDE)（本项目使用的构建 IDE）
- JDK 17+
- Android SDK：compileSdk 37 / targetSdk 37 / minSdk 31，构建工具 37

> ⚠️ 构建前请把 `app/zxapp.keystore` 换成自己的签名库，并修改 `app/build.gradle.kts` 里的 `storePassword` / `keyPassword` / `keyAlias`；**强烈建议把这些值改从 `local.properties` 或环境变量读取，不要提交明文密码**。

**版本号说明**：`versionCode` 为纪元分钟数（单调递增、每分钟唯一，Android 上限 2100000000 内），`versionName` 形如 `1.1_beta_yyyyMMdd_HHmmss`，同一构建内两者保持一致（配置阶段取一次时间），APK 输出名带完整时间戳。

---

## 🗂️ 项目结构

```
app/src/main/kotlin/myzxapp2/music_editor/
├── MainActivity.kt              # 入口 Activity（启动屏、权限引导、返回键层级语义、
│                               #   ACTION_SEND 分享接收、全局页面转场、Snackbar）
├── CrashReportActivity.kt      # 崩溃报告页（跑在独立 :crash 进程，可分享报告）
├── MusicApplication.kt         # Application：设置 / 资源 / 崩溃处理 / Coil 初始化
├── data/
│   ├── MusicFile.kt            # 音乐文件数据模型（EditableTag / SaveRequest / DirEntry）
│   ├── MusicRepository.kt      # 目录浏览 + 标签读 / 写 / 删 / 重命名（jaudiotagger，
│   │                           #   MP4 分支走自研解析器，4 路并发批量读取）
│   ├── Mp4TagReader.kt         # 自研 MP4 标签读取器（绕开损坏的 jcodec，
│   │                           #   ilst 解析 + covr 封面 + MediaMetadataRetriever 取音频头）
│   ├── Mp4TagWriter.kt         # 自研 MP4 标签写入器（重建 ilst + 修正 stco/co64
│   │                           #   chunk 偏移，mdat 原样拷贝）
│   ├── OnlineTagSearch.kt      # 在线多源搜索 + 封面 / 歌词拉取（OkHttp，
│   │                           #   四源：网易云 / QQ / iTunes / MusicBrainz）
│   ├── UpdateChecker.kt        # GitHub Releases 版本更新检查（releases/latest
│   │                           #   + prerelease 回退，版本比较算法）
│   └── AppSettings.kt          # 设置存储（Compose State + SharedPreferences，
│                               #   11 个设置项 + ThemeMode / ScrimMode 枚举）
├── ui/
│   ├── MusicViewModel.kt        # 状态中枢（目录监听 / 分页加载 / 在线搜索流水线 /
│   │                           #   分享落地 / 编辑页数据源）
│   ├── components/              # 通用组件（ArtworkImage / FastScroller /
│   │                           #   formatDuration / sectionLabelOf 等）
│   ├── screens/                # MusicListScreen / TagEditorScreen /
│   │                           #   OnlineSearchScreen / SettingsScreen
│   └── theme/                  # Material You 主题（Color / Type / Theme）
├── widget/
│   └── AppLauncherWidgetProvider.kt  # 桌面启动器小部件
└── util/
    ├── CrashHandler.kt         # 全局未捕获异常处理（独立进程跳转 + 双保险落盘）
    ├── LogWriter.kt            # 日志落盘（HTML，与崩溃日志同文件方便回溯）
    └── Strs.kt                 # 非 Composable 层读资源字符串（i18n）
```

资源目录：`res/values`（中文）+ `res/values-en`（英文）双语言 · `res/xml`（file_paths / app_widget_info / locale_config）· `res/layout`（小部件布局）· `res/mipmap`（启动器图标）。

---

## 🤝 关于参考应用

本项目最初以某开源「音乐标签」应用为交互参考进行复刻实现：目录浏览模型、字段编辑行为、在线搜索源的接口选择（网易云 / QQ 旧版公开 API、iTunes、MusicBrainz）、歌词原文+译文拼接规则等均对齐参考应用。

在实现过程中做了以下**有意为之的改进与差异**：

- 🎨 用 Compose + Material You 重写 UI（动态取色、深浅色即时切换、弹簧动效、启动屏、形变卡片）
- 📦 MP4 家族标签读写自研实现，修复了 jaudiotagger 在 Android 上依赖损坏导致 m4a 无法解析的问题
- 🎤 修复了参考应用中歌词字段写入被静默吞掉的问题（USLT 帧直写）
- ⚡ 列表加载改为 8 条一批上屏 + 4 路并发 IO + 可选分页（每批 100）+ 封面双档采样解码，大目录性能更好
- 🔓 在线源去掉了需要 token / 加密签名的私有接口，只使用公开免签名接口
- 🧱 崩溃处理改为独立进程渲染报告页，避免同进程 kill 导致「崩了但什么都不显示」
- 📥 新增参考应用没有的「接收分享」入口（ACTION_SEND 直达编辑页）

---

## ✍️ 作者

- **作者**：zzzzzxxx1115 & qwen4max
- **本页面说明**：本 README 页面由 AI 100% 撰写（代码由作者维护）

---

## 📜 许可证

本项目基于 [MIT License](LICENSE) 开源 —— 保留所有权利。