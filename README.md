# 朕的音乐

一款 Android 音乐文件标签编辑器：像文件管理器一样浏览目录，批量查看 / 编辑 / 补全音乐文件的元标签与内嵌封面，并支持联网自动匹配标签与歌词。

![Platform](https://img.shields.io/badge/Platform-Android%2017%20%28API%2037%29-blue)
![Min SDK](https://img.shields.io/badge/Min%20SDK-36-red)
![UI](https://img.shields.io/badge/UI-Jetpack%20Compose%20Material%20You-green)
![Language](https://img.shields.io/badge/Language-Kotlin-blue)

---

## 目录

- [功能特性](#功能特性)
- [支持的音乐格式](#支持的音乐格式)
- [截图](#截图)
- [技术栈](#技术栈)
- [权限说明](#权限说明)
- [构建指南](#构建指南)
- [项目结构](#项目结构)
- [关于参考应用](#关于参考应用)
- [许可证](#许可证)

---

## 功能特性

### 目录浏览

- **文件管理器式浏览**：不递归扫描全盘，从 `/sdcard` 根目录逐层翻目录，每层只列出直接子项（子文件夹 + 音频文件），启动快、空间感知清晰。
- **智能排序**：文件夹永远排在音频文件前面；同类按名称排序，中文文件名按拼音排序（ICU Collator），英文按字母序，数字自然排序。
- **最近目录记忆**：上次浏览的目录位置会持久化，下次启动直接回到原位。
- **隐藏文件开关**：设置里可显示以 `.` 开头的隐藏文件 / 目录。

### 标签编辑

- 支持编辑字段：**标题、艺术家、专辑、专辑艺术家、年份、音轨号、碟号、流派、备注、歌词**。
- **内嵌封面**：查看当前封面、替换为本地图片（JPEG 质量 92）、移除封面。
- **空字段即清除**：输入框留空保存时，对应标签会被删除（而不是写入空串）。
- **歌词专项处理**：ID3v2 系（MP3）直接写 USLT 帧（UTF-8 编码，中文不乱码）；FLAC/OGG/VorbisComment 系走标准 LYRICS 字段，规避 jaudiotagger 在部分实现的 KeyNotFoundException 静默吞写的问题。
- **保存后自动回读**：落盘后重新读取文件，界面与磁盘内容完全一致；并通知 MediaScanner 刷新系统媒体库。
- **文件操作**：长按支持删除文件、重命名文件（重名自动拦截，绝不静默覆盖）。

### 在线标签匹配

- **多数据源合并搜索**（`全部 / 网易云 / QQ音乐 / iTunes / MusicBrainz`），结果去重合并并标注来源徽标。
- **智能关键词回退**：标题+艺术家 → 专辑+艺术家 → 专辑名 → 文件名猜测（自动去掉开头的音轨序号），标签写错也能搜到。
- **iTunes 地区自适应**：中国区无曲库，默认按 `tw → hk → us` 逐区尝试，设置里也可固定地区。
- **一键填入**：点选搜索结果后，只覆盖有值的字段，已有标签不会被清空；音轨号自动写成 `当前/总数` 形式。
- **在线封面**：下载高清封面写回文件内嵌。
- **在线歌词**：网易云 / QQ 结果点选后自动拉取 LRC，原文 + 译文按设置里的连接符逐行拼接。

### 性能与体验

- **列表批量读取 4 路并发 IO**，大目录加载速度线性提升。
- **封面低质量加载**：列表封面长边压到 256px 内 + RGB_565 采样解码，单图内存从 ~4MB 降到 ~128KB，滑动更顺；设置里可完全关闭封面解码。
- **Material You 动态取色**：深浅色由设置决定（跟随系统 / 浅色 / 深色），选中即切换无需重启；全局弹簧动效（MotionScheme.expressive）。
- **加载遮罩三选一**：半透明纱幕（默认）/ 高斯模糊（RenderEffect）/ 不遮罩。
- **单文件容错**：损坏文件不会拖垮整个目录加载，该行以警告样式显示错误原因。

---

## 支持的音乐格式

| 格式 | 读取 | 写入 | 说明 |
|------|:----:|:----:|------|
| MP3 | ✔ | ✔ | ID3v1 / ID3v2.2-2.4，歌词走 USLT 帧 |
| FLAC | ✔ | ✔ | VorbisComment + PICTURE 块 |
| M4A / M4B / M4R | ✔ | ✔ | **自研 Mp4TagReader / Mp4TagWriter**（jaudiotagger 的 jcodec 依赖损坏，重建 ilst + 修正 stco/co64 chunk 偏移，mdat 原样拷贝不损坏音频） |
| OGG / OGA / Opus | ✔ | ✔ | VorbisComment / OpusTags |
| WAV | ✔ | ✔ | 内嵌 ID3 chunk |
| WMA | ✔ | ✔ | ASF 标签 |
| AIFF / AIF | ✔ | ✔ | 内嵌 ID3 |
| DSF | ✔ | ✔ | DSD 内嵌 ID3v2 |
| APE / DFF | ✔（受限） | — | 只读或标签支持有限，读取失败走兜底提示，不崩溃 |

---

## 截图

> 建议发布时在 `screenshots/` 目录放几张实拍图（列表浏览、标签编辑、在线搜索、设置），GitHub 仓库首页会自动展示。

| 列表浏览 | 标签编辑 | 在线搜索 | 设置 |
|:---:|:---:|:---:|:---:|
| _待补充_ | _待补充_ | _待补充_ | _待补充_ |

---

## 技术栈

- **语言**：Kotlin
- **UI**：Jetpack Compose + Material3（MaterialExpressiveTheme、Material You 动态取色）
- **架构**：单 Activity + Compose Screen / ViewModel；数据层 `object` 单例仓库（`MusicRepository` / `OnlineTagSearch` / `AppSettingsStore`）
- **标签读写**：[jaudiotagger](https://github.com/JavaZOOM/jaudiotagger) 2.3.15（MP4 家族除外，自研解析器）
- **网络**：OkHttp（单例 client，enqueue 回调经 `suspendCancellableCoroutine` 桥接为挂起函数，协程取消时同步 cancel 请求）
- **图片加载**：Coil 3（复用同一 OkHttpClient）
- **异步**：Kotlin Coroutines（磁盘 IO 一律 `Dispatchers.IO`，绝不阻塞主线程）
- **存储**：SharedPreferences（设置 + 上次浏览目录位置）
- **构建**：Gradle Kotlin DSL + Version Catalog（`gradle/libs.versions.toml`）

---

## 权限说明

| 权限 | 用途 |
|------|------|
| `MANAGE_EXTERNAL_STORAGE` | 直接读写外部存储中的音频文件（应用的核心能力，需要用户在系统设置里授予「所有文件访问权限」） |
| `INTERNET` | 在线标签搜索（网易云 / QQ / iTunes / MusicBrainz）与下载在线封面、歌词 |
| `READ_MEDIA_AUDIO` / `READ_EXTERNAL_STORAGE` | 媒体读取兜底（授权引导前的展示） |

---

## 构建指南

环境要求：

- Android Studio（最新稳定版）
- JDK 17+
- Android SDK：compileSdk 37 / targetSdk 37 / minSdk 36，构建工具 37

```bash
# 克隆仓库
git clone https://github.com/<your-name>/musictageditor.git
cd musictageditor

# 构建 Debug APK
./gradlew assembleDebug

# 构建 Release APK
./gradlew assembleRelease
```

版本号说明：`versionCode` 为纪元分钟数（单调递增、每分钟唯一），`versionName` 形如 `1129beta_yyyyMMdd_HHmmss`，同一构建内两者保持一致，APK 输出名带完整时间戳。

**构建工具**：本项目使用 [ACS IDE](https://github.com/AndroidCSIDE/ACSIDE) 构建。

---

## 项目结构

```
app/src/main/kotlin/myzxapp2/music_editor/
├── MainActivity.kt              # 入口 Activity
├── MusicApplication.kt         # Application：初始化设置 / Coil
├── data/
│   ├── MusicFile.kt             # 音乐文件数据模型（EditableTag / SaveRequest 等）
│   ├── MusicRepository.kt       # 目录浏览 + 标签读 / 写 / 删 / 重命名（jaudiotagger）
│   ├── Mp4TagReader.kt          # 自研 MP4 标签读取器（绕开损坏的 jcodec）
│   ├── Mp4TagWriter.kt          # 自研 MP4 标签写入器（重建 ilst + 修正 chunk 偏移）
│   ├── OnlineTagSearch.kt       # 在线多源搜索 + 封面 / 歌词拉取（OkHttp）
│   └── AppSettings.kt           # 设置存储（Compose State + SharedPreferences）
├── ui/
│   ├── MusicViewModel.kt        # 界面状态与业务编排
│   ├── components/              # 通用组件（列表项、快速滚动条等）
│   ├── screens/                 # MusicList / TagEditor / OnlineSearch / Settings
│   └── theme/                   # Material You 主题（Color / Type / Theme）
└── util/LogWriter.kt            # 日志落盘工具
```

---

## 关于参考应用

本项目最初以某开源「音乐标签」应用为交互参考进行复刻实现：目录浏览模型、字段编辑行为、在线搜索源的接口选择（网易云 / QQ 旧版公开 API、iTunes、MusicBrainz）、歌词原文+译文拼接规则等均对齐参考应用。

在实现过程中做了以下**有意为之的改进与差异**：

- 用 Compose + Material You 重写 UI（动态取色、深浅色即时切换、弹簧动效）；
- MP4 家族标签读写自研实现，修复了 jaudiotagger 在 Android 上依赖损坏导致 m4a 无法解析的问题；
- 修复了参考应用中歌词字段写入被静默吞掉的问题；
- 列表加载改为 4 路并发 + 封面低质量采样解码，大目录性能更好；
- 在线源去掉了需要 token / 加密签名的私有接口，只使用公开免签名接口。

---

## 作者

- **作者**：zzzzzxxx1115 & qwen4max
- **本页面说明**：本 README 页面由 AI 100% 撰写（代码由作者维护）。

---

## 许可证

本项目基于 [MIT License](LICENSE) 开源 —— 保留所有权利。
