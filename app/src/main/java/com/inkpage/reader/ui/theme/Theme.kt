package com.inkpage.reader.ui.theme

import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color
import com.inkpage.reader.domain.model.ReaderTheme

private val LightColorScheme = lightColorScheme(
    primary = LightPrimary,
    onPrimary = LightOnPrimary,
    primaryContainer = LightPrimaryContainer,
    onPrimaryContainer = LightOnPrimaryContainer,
    secondary = LightSecondary,
    onSecondary = LightOnSecondary,
    background = LightBackground,
    onBackground = LightOnBackground,
    surface = LightSurface,
    onSurface = LightOnSurface,
    surfaceVariant = LightSurfaceVariant,
    onSurfaceVariant = LightOnSurfaceVariant,
    outline = LightOutline,
)

private val DarkColorScheme = darkColorScheme(
    primary = DarkPrimary,
    onPrimary = DarkOnPrimary,
    primaryContainer = DarkPrimaryContainer,
    onPrimaryContainer = DarkOnPrimaryContainer,
    secondary = DarkSecondary,
    onSecondary = DarkOnSecondary,
    background = DarkBackground,
    onBackground = DarkOnBackground,
    surface = DarkSurface,
    onSurface = DarkOnSurface,
    surfaceVariant = DarkSurfaceVariant,
    onSurfaceVariant = DarkOnSurfaceVariant,
    outline = DarkOutline,
)

@Composable
fun InkPageTheme(
    readerTheme: ReaderTheme? = null,
    darkTheme: Boolean = isSystemInDarkTheme(),
    content: @Composable () -> Unit,
) {
    // 阅读主题驱动全局配色：暗色主题切暗色盘，护眼类主题叠加底色
    val dark = when (readerTheme) {
        ReaderTheme.DARK -> true
        null -> darkTheme
        else -> false
    }
    val colorScheme = when {
        dark -> DarkColorScheme
        // 护眼类主题需同步覆盖 surface 色阶（顶栏/卡片/底栏）与 primaryContainer（FAB），
        // 否则这些组件仍用亮色盘的纯白/靛蓝，与背景色脱节
        readerTheme == ReaderTheme.SEPIA -> LightColorScheme.copy(
            background = Color(ReadingThemes.Sepia.background),
            surface = Color(0xFFF9F0DD),
            surfaceVariant = Color(0xFFEADCC2),
            surfaceContainerLowest = Color(0xFFFCF6E8),
            surfaceContainerLow = Color(0xFFF7EDD7),
            surfaceContainer = Color(0xFFF1E4C9),
            surfaceContainerHigh = Color(0xFFEBDBBC),
            surfaceContainerHighest = Color(0xFFE5D3AF),
            primaryContainer = Color(0xFFE6D3AE),
            onPrimaryContainer = Color(0xFF4A3B26),
        )
        readerTheme == ReaderTheme.GREEN -> LightColorScheme.copy(
            background = Color(ReadingThemes.Green.background),
            surface = Color(0xFFD9EEDB),
            surfaceVariant = Color(0xFFBEDCC2),
            surfaceContainerLowest = Color(0xFFE3F2E4),
            surfaceContainerLow = Color(0xFFD3EBD6),
            surfaceContainer = Color(0xFFC6E3CA),
            surfaceContainerHigh = Color(0xFFBADBBF),
            surfaceContainerHighest = Color(0xFFAED3B4),
            primaryContainer = Color(0xFFABD6B2),
            onPrimaryContainer = Color(0xFF23302A),
        )
        readerTheme == ReaderTheme.PURPLE -> LightColorScheme.copy(
            background = Color(ReadingThemes.Purple.background),
            surface = Color(0xFFF5F0F9),
            surfaceVariant = Color(0xFFE4D9ED),
            surfaceContainerLowest = Color(0xFFFAF6FC),
            surfaceContainerLow = Color(0xFFF2EBF7),
            surfaceContainer = Color(0xFFEBE1F2),
            surfaceContainerHigh = Color(0xFFE4D7ED),
            surfaceContainerHighest = Color(0xFFDCCDE8),
            primaryContainer = Color(0xFFDBCAE9),
            onPrimaryContainer = Color(0xFF3D2E52),
        )
        else -> LightColorScheme
    }
    MaterialTheme(
        colorScheme = colorScheme,
        typography = Typography,
        content = content,
    )
}
