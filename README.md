<div align="center">

# 弦诵 · XianSong

**离线优先的 Android 电子书阅读器 · EPUB / PDF / TXT · 神经网络离线朗读**

*「春诵夏弦」—— 《礼记·文王世子》*

[![License: GPL v3](https://img.shields.io/badge/License-GPLv3-blue.svg)](LICENSE)
![Platform](https://img.shields.io/badge/Platform-Android%208.0%2B-brightgreen)
![Kotlin](https://img.shields.io/badge/Kotlin-2.0-purple)
[![Release](https://img.shields.io/github/v/release/XanthanL/XianSong?label=Download&color=orange)](https://github.com/XanthanL/XianSong/releases/latest)

[简体中文](#应用预览) | [English](#english)

</div>

---

## 应用预览

<!-- 截图就位后解开下方注释（图片放入 docs/screenshots/，文件名对应）：
<div align="center">

| 书架 | 阅读 | 朗读 | 主题 |
|:---:|:---:|:---:|:---:|
| <img src="docs/screenshots/shelf.png" width="200"/> | <img src="docs/screenshots/reader.png" width="200"/> | <img src="docs/screenshots/tts.png" width="200"/> | <img src="docs/screenshots/themes.png" width="200"/> |

</div>
-->

> 📷 截图整理中，敬请期待。

## 功能特性

### 📖 阅读
- **多格式支持**：EPUB / PDF / TXT（TXT 自动转换为 EPUB，智能识别 GBK/UTF-8 编码与章节结构）
- **翻页 / 滚动**双模式，横滑手势导航，跨章节无缝滑动
- **个性化排版**：字号、行距、页边距、多套配色主题（含雾紫、黛紫渐变等）
- 自定义书架背景图片（支持色彩淡化调节），书架与阅读页背景统一

### 🔊 离线朗读（TTS）
- 基于 [sherpa-onnx](https://github.com/k2-fsa/sherpa-onnx) 的**神经网络离线语音合成**，无需联网、不上传任何数据
- 支持导入外部 VITS 语音包（如 `vits-melo-tts-zh_en`，中英混读）
- 系统 TTS 自动兜底
- 朗读句子**高亮跟随**，**双击任意句子跳转朗读**
- 通知栏媒体控制（前台服务），后台持续朗读

### 📚 书架管理
- **自动扫描**设备中的 EPUB/PDF 一键批量导入（含进度显示）
- **SHA-256 去重**：重复书籍自动跳过
- **子书架分组**：自定义命名、长按拖动排序、书籍在书架间互斥归属
- 长按**多选**：批量删除 / 批量移动（支持全选）
- 中英双语界面

## 下载安装

前往 [Releases](https://github.com/XanthanL/XianSong/releases/latest) 下载最新 APK 直接安装（要求 Android 8.0+，仅支持 arm64 设备）。

> 安装后如需高质量离线朗读，请参阅下方[语音包下载](#语音包下载)。

## 构建

**环境要求**：Android Studio（JDK 17）、Android SDK 34

```bash
git clone https://github.com/XanthanL/XianSong.git
cd XianSong
./gradlew assembleDebug
```

说明：
- 依赖仓库已配置阿里云镜像，国内网络可直接构建；
- `app/libs/` 内已包含 sherpa-onnx 预编译 AAR（Apache-2.0，源自其 [GitHub Releases](https://github.com/k2-fsa/sherpa-onnx/releases)），无需额外下载；
- Release 签名配置读取根目录 `keystore.properties`（不入库），缺省时仅可构建 debug 包。

## 语音包下载

本仓库**不包含**任何语音模型。如需高质量离线朗读，请自行下载模型包并在应用内「设置 → 语音包导入」导入：

| 模型 | 语言 | 大小 | 下载 |
|------|------|------|------|
| vits-melo-tts-zh_en | 中英混合 | ~163 MB | [GitHub](https://github.com/k2-fsa/sherpa-onnx/releases/download/tts-models/vits-melo-tts-zh_en.tar.bz2) |

更多模型见 [sherpa-onnx tts-models](https://github.com/k2-fsa/sherpa-onnx/releases/tag/tts-models)。模型版权归其原作者所有（MeloTTS 系列基于 MIT 许可），请遵循各模型自身的许可条款。

## 版权与免责声明

1. **内容免责**：弦诵是一款纯本地阅读工具，**不提供、不内置、不链接任何书籍资源**。用户须自行确保导入内容拥有合法授权，由导入内容产生的一切版权责任由用户自行承担。
2. **语音模型**：语音模型不随本仓库分发，其版权归原作者所有，仅建议用于个人学习用途。
3. **名称出处**：「弦诵」取自《礼记·文王世子》「春诵夏弦」，泛指读书讲学、弦歌诵读之声。
4. **无担保**：本软件按「现状」提供，不附带任何明示或暗示的担保，详见 [LICENSE](LICENSE)。

## 第三方开源组件

| 组件 | 用途 | 许可证 |
|------|------|--------|
| [Readium Kotlin Toolkit](https://github.com/readium/kotlin-toolkit) | EPUB/PDF 解析与渲染 | BSD-3-Clause |
| [sherpa-onnx](https://github.com/k2-fsa/sherpa-onnx) | 离线神经网络语音合成 | Apache-2.0 |
| Jetpack Compose / AndroidX / Room / DataStore | UI 与数据框架 | Apache-2.0 |
| [Hilt](https://dagger.dev/hilt/) | 依赖注入 | Apache-2.0 |
| [Coil](https://github.com/coil-kt/coil) | 封面图片加载 | Apache-2.0 |
| [Kotlinx Coroutines](https://github.com/Kotlin/kotlinx.coroutines) | 异步框架 | Apache-2.0 |
| [Timber](https://github.com/JakeWharton/timber) | 日志 | Apache-2.0 |
| [Apache Commons Compress](https://commons.apache.org/proper/commons-compress/) | 语音包解压 | Apache-2.0 |

感谢以上项目的作者与贡献者。

## 许可证

本项目基于 [GNU General Public License v3.0](LICENSE) 开源。

```
XianSong — an offline-first ebook reader for Android
Copyright (C) 2026  XanthanL

This program is free software: you can redistribute it and/or modify
it under the terms of the GNU General Public License as published by
the Free Software Foundation, either version 3 of the License, or
(at your option) any later version.
```

---

## English

**XianSong** (弦诵, *"strings and chanting"*, from the Confucian classic *Book of Rites*) is an offline-first ebook reader for Android.

### Features
- **Formats**: EPUB / PDF / TXT (TXT auto-converted to EPUB with GBK/UTF-8 detection and chapter recognition)
- **Offline neural TTS** powered by [sherpa-onnx](https://github.com/k2-fsa/sherpa-onnx) — import external VITS voice packs (e.g. `vits-melo-tts-zh_en` for mixed Chinese/English), sentence highlighting follows the narration, **double-tap any sentence to jump the narration there**; falls back to system TTS
- **Library**: device-wide auto scan & batch import with progress, SHA-256 deduplication, custom sub-shelves with drag-to-reorder, long-press multi-select for batch delete/move
- **Reading**: paginated & scroll modes, swipe navigation across chapters, rich typography and theming options, custom shelf background
- Fully bilingual UI (Simplified Chinese / English)

### Download
Grab the latest APK from [Releases](https://github.com/XanthanL/XianSong/releases/latest) (Android 8.0+, arm64 only).

### Build
Android Studio with JDK 17, then `./gradlew assembleDebug`. The prebuilt sherpa-onnx AAR (Apache-2.0) is included under `app/libs/`.

### Disclaimer
XianSong is a purely local reading tool. It does **not** provide, bundle, or link to any book content. Users are solely responsible for ensuring they have legal rights to the content they import. Voice models are not distributed with this repository; download them from [sherpa-onnx releases](https://github.com/k2-fsa/sherpa-onnx/releases/tag/tts-models) and respect their respective licenses.

### License
[GPL-3.0](LICENSE)
