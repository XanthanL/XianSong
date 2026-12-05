package com.inkpage.reader.domain.model

import androidx.annotation.StringRes
import com.inkpage.reader.R

/** 阅读页面配色主题。 */
enum class ReaderTheme { LIGHT, SEPIA, GREEN, PURPLE, DARK }

/** 字体族选择（映射到 Readium FontFamily / 系统字体）。 */
enum class ReaderFontFamily(@StringRes val labelRes: Int) {
    SANS_SERIF(R.string.font_sans_serif),
    SERIF(R.string.font_serif),
    SYSTEM(R.string.font_system),
}

/** 翻页模式。 */
enum class ReadingProgression { PAGINATED, SCROLL }

/** 书架页背景模式。 */
enum class LibraryBackgroundMode(@StringRes val labelRes: Int) {
    /** 用户自选图片（与阅读背景共用同一张） */
    IMAGE(R.string.bg_mode_image),
    /** 预设纯色 */
    COLOR(R.string.bg_mode_color),
    /** 跟随阅读主题背景色 */
    THEME(R.string.bg_mode_theme),
}

/** 文本对齐方式。 */
enum class TextAlignment { START, JUSTIFY }

/**
 * 用户阅读偏好设置，持久化于 DataStore，实时应用到阅读器渲染。
 *
 * @param fontSizePercent 字号百分比，100 = 原始大小，范围 [50, 250]
 * @param lineHeight 行距倍数，范围 [1.0, 2.5]
 * @param pageMarginsDp 页边距（dp），范围 [0, 60]
 * @param letterSpacing 字间距 em，范围 [0.0, 0.5]
 * @param paragraphSpacing 段间距 em，范围 [0.0, 2.0]
 * @param brightness 屏幕亮度覆盖 [0f,1f]；-1f 表示跟随系统
 * @param keepScreenOn 阅读时保持屏幕常亮
 * @param publisherStyles 是否保留出版商原始样式
 * @param backgroundImagePath 自定义背景图本地路径（书架与阅读共用），空表示不使用
 * @param backgroundImageAlpha 背景图叠加浓度 [0.05, 0.3]，越大纹理越明显，但也会压低正文对比度
 * @param libraryBackgroundMode 书架页背景模式，默认跟随主题
 * @param libraryBackgroundColor 书架纯色背景 ARGB 值（COLOR 模式下生效）
 * @param libraryBackgroundDim 书架背景图淡化程度 [0, 0.8]，0 为原图，越大越接近主题底色
 * @param showLibrarySearchBar 书架页是否显示搜索栏，默认隐藏
 */
data class ReaderPreferences(
    val theme: ReaderTheme = ReaderTheme.PURPLE,
    val fontFamily: ReaderFontFamily = ReaderFontFamily.SERIF,
    val fontSizePercent: Int = 140,
    val lineHeight: Float = 1.65f,
    val pageMarginsDp: Int = 24,
    val letterSpacing: Float = 0.04f,
    val paragraphSpacing: Float = 0.5f,
    val progression: ReadingProgression = ReadingProgression.PAGINATED,
    val textAlignment: TextAlignment = TextAlignment.JUSTIFY,
    val brightness: Float = -1f,
    val keepScreenOn: Boolean = true,
    val publisherStyles: Boolean = false,
    val followSystemDarkTheme: Boolean = false,
    val backgroundImagePath: String = "",
    val backgroundImageAlpha: Float = 0.1f,
    val libraryBackgroundMode: LibraryBackgroundMode = LibraryBackgroundMode.THEME,
    val libraryBackgroundColor: Long = 0xFFF4E8D1,
    val libraryBackgroundDim: Float = 0.25f,
    val showLibrarySearchBar: Boolean = false,
) {
    companion object {
        const val FONT_SIZE_MIN = 50
        const val FONT_SIZE_MAX = 250
        const val LINE_HEIGHT_MIN = 1.0f
        const val LINE_HEIGHT_MAX = 2.5f
        const val MARGIN_MIN = 0
        const val MARGIN_MAX = 60
        const val BG_ALPHA_MIN = 0.05f
        const val BG_ALPHA_MAX = 0.3f
        const val LIB_DIM_MIN = 0f
        const val LIB_DIM_MAX = 0.8f
    }
}

/** TTS 朗读偏好。 */
data class TtsPreferences(
    /** 语速倍率，1.0 为正常；默认略慢一档，给声母和标点停顿留出发音时间 */
    val speed: Float = 0.95f,
    /** 音调，1.0 为正常，范围 [0.5, 2.0] */
    val pitch: Float = 1.0f,
    /** 首选语音标识（TextToSpeech Voice.name），空表示默认 */
    val voiceId: String = "",
    /** 首选语言标签，如 zh-CN、en-US，空表示跟随书籍 */
    val languageTag: String = "",
    /** 使用神经网络语音（sherpa-onnx VITS，需导入语音包），关闭则用系统 TTS */
    val neuralVoice: Boolean = true,
    /** 神经语音音色编号，仅多音色语音包（Kokoro）生效 */
    val neuralSpeakerId: Int = 0,
)
