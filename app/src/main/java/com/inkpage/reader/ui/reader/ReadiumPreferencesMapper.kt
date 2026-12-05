package com.inkpage.reader.ui.reader

import com.inkpage.reader.domain.model.ReaderPreferences
import com.inkpage.reader.domain.model.ReaderTheme
import com.inkpage.reader.domain.model.ReadingProgression
import com.inkpage.reader.domain.model.TextAlignment
import com.inkpage.reader.ui.theme.ReadingThemes
import org.readium.r2.navigator.epub.EpubPreferences
import org.readium.r2.navigator.preferences.Color as ReadiumColor
import org.readium.r2.navigator.preferences.FontFamily
import org.readium.r2.navigator.preferences.TextAlign
import org.readium.r2.navigator.preferences.Theme
import org.readium.r2.shared.ExperimentalReadiumApi

/**
 * 将应用内的 [ReaderPreferences] 映射为 Readium 的 [EpubPreferences]，
 * 用于初始化与实时更新 EPUB 渲染样式。
 */
@OptIn(ExperimentalReadiumApi::class)
object ReadiumPreferencesMapper {

    fun toEpubPreferences(prefs: ReaderPreferences): EpubPreferences {
        val (theme, bg, text) = resolveTheme(prefs.theme)
        return EpubPreferences(
            theme = theme,
            backgroundColor = bg,
            textColor = text,
            fontFamily = mapFontFamily(prefs.fontFamily),
            fontSize = prefs.fontSizePercent / 100.0,
            lineHeight = prefs.lineHeight.toDouble(),
            pageMargins = (prefs.pageMarginsDp / 20.0).coerceIn(0.0, 4.0),
            letterSpacing = prefs.letterSpacing.toDouble(),
            paragraphSpacing = prefs.paragraphSpacing.toDouble(),
            textAlign = mapTextAlign(prefs.textAlignment),
            scroll = prefs.progression == ReadingProgression.SCROLL,
            publisherStyles = prefs.publisherStyles,
        )
    }

    private data class ThemeColors(val theme: Theme, val background: ReadiumColor?, val text: ReadiumColor?)

    /**
     * 每套主题都显式传入前景/背景色：Readium 内置主题的默认底色是纯白/纯黑，
     * 与 Compose 顶栏的暖纸色脱节，也是长时间阅读最刺眼的两个极端。
     */
    private fun resolveTheme(theme: ReaderTheme): ThemeColors {
        val (readiumTheme, colors) = when (theme) {
            ReaderTheme.LIGHT -> Theme.LIGHT to ReadingThemes.Light
            ReaderTheme.DARK -> Theme.DARK to ReadingThemes.Dark
            ReaderTheme.SEPIA -> Theme.SEPIA to ReadingThemes.Sepia
            // Readium 无内置豆沙绿/雾紫主题：用浅色基底 + 自定义色阶
            ReaderTheme.GREEN -> Theme.LIGHT to ReadingThemes.Green
            ReaderTheme.PURPLE -> Theme.LIGHT to ReadingThemes.Purple
        }
        return ThemeColors(
            readiumTheme,
            ReadiumColor(colors.background.toInt()),
            ReadiumColor(colors.text.toInt()),
        )
    }

    private fun mapFontFamily(family: com.inkpage.reader.domain.model.ReaderFontFamily): FontFamily? =
        when (family) {
            com.inkpage.reader.domain.model.ReaderFontFamily.SERIF -> FontFamily.SERIF
            com.inkpage.reader.domain.model.ReaderFontFamily.SANS_SERIF -> FontFamily.SANS_SERIF
            com.inkpage.reader.domain.model.ReaderFontFamily.SYSTEM -> null
        }

    private fun mapTextAlign(alignment: TextAlignment): TextAlign = when (alignment) {
        TextAlignment.JUSTIFY -> TextAlign.JUSTIFY
        TextAlignment.START -> TextAlign.START
    }
}
