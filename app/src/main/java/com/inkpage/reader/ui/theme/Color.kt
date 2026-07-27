package com.inkpage.reader.ui.theme

import androidx.compose.ui.graphics.Color

// ---------- 品牌色（简洁大气的靛墨蓝 + 米纸白） ----------
val InkBlue = Color(0xFF26343F)
val InkBlueLight = Color(0xFF51606C)
val PaperWhite = Color(0xFFFAF7F0)
val AccentAmber = Color(0xFFC98A2D)

// Light scheme
val LightPrimary = InkBlue
val LightOnPrimary = Color(0xFFFFFFFF)
val LightPrimaryContainer = Color(0xFFD5E0EA)
val LightOnPrimaryContainer = Color(0xFF0E1B24)
val LightSecondary = AccentAmber
val LightOnSecondary = Color(0xFFFFFFFF)
val LightBackground = PaperWhite
val LightOnBackground = Color(0xFF1B1B18)
val LightSurface = Color(0xFFFFFFFF)
val LightOnSurface = Color(0xFF1B1B18)
val LightSurfaceVariant = Color(0xFFEDE9DF)
val LightOnSurfaceVariant = Color(0xFF49473F)
val LightOutline = Color(0xFF7A776C)

// Dark scheme
val DarkPrimary = Color(0xFFAFC6D8)
val DarkOnPrimary = Color(0xFF16242E)
val DarkPrimaryContainer = Color(0xFF334552)
val DarkOnPrimaryContainer = Color(0xFFD5E0EA)
val DarkSecondary = Color(0xFFE3B96A)
val DarkOnSecondary = Color(0xFF3A2A0C)
val DarkBackground = Color(0xFF14161A)
val DarkOnBackground = Color(0xFFE4E2DC)
val DarkSurface = Color(0xFF1B1E23)
val DarkOnSurface = Color(0xFFE4E2DC)
val DarkSurfaceVariant = Color(0xFF2A2E34)
val DarkOnSurfaceVariant = Color(0xFFC6C4BC)
val DarkOutline = Color(0xFF90948C)

// ---------- 阅读页面配色方案（应用于 EPUB 渲染） ----------
data class ReadingColors(val background: Long, val text: Long)

object ReadingThemes {
    /** 亮色（纸白） */
    val Light = ReadingColors(background = 0xFFFAF7F0, text = 0xFF2B2B26)
    /** 暗色（夜间） */
    val Dark = ReadingColors(background = 0xFF121212, text = 0xFFB8B6B0)
    /** 护眼（羊皮纸） */
    val Sepia = ReadingColors(background = 0xFFF4E8D1, text = 0xFF4A3B26)
    /** 豆沙绿（护眼） */
    val Green = ReadingColors(background = 0xFFCCE8CF, text = 0xFF23302A)
    /** 雾紫（呼应紫云背景） */
    val Purple = ReadingColors(background = 0xFFEFE8F4, text = 0xFF3D2E52)
}

// ---------- 书架纯色背景的渐变预设 ----------

/**
 * 以“基准色”为键的渐变预设：命中时书架背景渲染为对角渐变而非纯色。
 * 基准色仍照常存入 DataStore，旧版本/其他取色逻辑（如 FAB 自适应）不受影响。
 */
val LibraryGradientPresets: Map<Long, List<Long>> = mapOf(
    // 黛紫：左上柔光紫 → 基准深紫 → 右下暮夜紫
    0xFF463366L to listOf(0xFF5E4788, 0xFF463366, 0xFF2B2044),
)
