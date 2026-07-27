package com.inkpage.reader.ui.reader

import com.inkpage.reader.domain.model.ReaderPreferences
import com.inkpage.reader.domain.model.ReaderTheme
import com.inkpage.reader.domain.model.ReadingProgression
import com.inkpage.reader.domain.model.TextAlignment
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

    private fun resolveTheme(theme: ReaderTheme): ThemeColors = when (theme) {
        ReaderTheme.LIGHT -> ThemeColors(Theme.LIGHT, null, null)
        ReaderTheme.DARK -> ThemeColors(Theme.DARK, null, null)
        ReaderTheme.SEPIA -> ThemeColors(Theme.SEPIA, null, null)
        // Readium 无内置豆沙绿主题：以浅色为基底叠加自定义前景/背景色
        ReaderTheme.GREEN -> ThemeColors(
            Theme.LIGHT,
            ReadiumColor(0xFFCCE8CF.toInt()),
            ReadiumColor(0xFF23302A.toInt()),
        )
        // 雾紫同理：浅色基底 + 自定义淡紫底/深梅子紫文字
        ReaderTheme.PURPLE -> ThemeColors(
            Theme.LIGHT,
            ReadiumColor(0xFFEFE8F4.toInt()),
            ReadiumColor(0xFF3D2E52.toInt()),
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
