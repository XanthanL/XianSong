package com.inkpage.reader.ui.theme

import android.provider.Settings
import androidx.compose.animation.core.CubicBezierEasing
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material3.ColorScheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.platform.LocalContext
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

/**
 * 全站唯一的动效 token。极简不是为了“没有动画”，而是让每次运动都有明确目的：
 * 进入用强 ease-out 立刻响应，退出更短；位移幅度控制在几dp的呼吸量级。
 */
object Motion {
    /** 强 ease-out：起步快、收尾稳，不用系统自带 ease-out（太软）。 */
    val EaseOut = CubicBezierEasing(0.23f, 1f, 0.32f, 1f)
    const val LAUNCH_MS = 220
    const val CONTENT_MS = 200
    const val ENTER_MS = 180
    const val EXIT_MS = 130
    const val PROGRESS_MS = 240
}

/** 跟随系统「动画时长缩放」，0 时只保留极短的透明度过渡，不保留位移。 */
@Composable
fun rememberMotionScale(): Float {
    val context = LocalContext.current
    return remember(context) {
        runCatching {
            Settings.Global.getFloat(
                context.contentResolver,
                Settings.Global.ANIMATOR_DURATION_SCALE,
                1f,
            )
        }.getOrDefault(1f).coerceIn(0f, 1f)
    }
}

fun motionDuration(base: Int, scale: Float): Int = (base * scale).toInt().coerceAtLeast(0)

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

/**
 * 由正文底色/字色派生整套色阶：顶栏、卡片、播放条与正文同处一个色温，
 * 不再为每套主题手抄十几个相近色值。派生比例都压得很低，避免控件“浮”起来。
 */
private fun readingColorScheme(colors: ReadingColors, dark: Boolean = false): ColorScheme {
    val base = if (dark) DarkColorScheme else LightColorScheme
    val bg = Color(colors.background)
    val fg = Color(colors.text)
    val towardLight = if (dark) 0.05f else 0.24f
    return base.copy(
        background = bg,
        onBackground = fg,
        surface = lerp(bg, Color.White, towardLight * 0.75f),
        onSurface = fg,
        surfaceVariant = lerp(bg, fg, 0.10f),
        onSurfaceVariant = lerp(fg, bg, 0.32f),
        outline = lerp(fg, bg, 0.48f),
        surfaceContainerLowest = lerp(bg, Color.White, towardLight),
        surfaceContainerLow = lerp(bg, Color.White, towardLight * 0.82f),
        surfaceContainer = lerp(bg, Color.White, towardLight * 0.62f),
        surfaceContainerHigh = lerp(bg, fg, 0.04f),
        surfaceContainerHighest = lerp(bg, fg, 0.08f),
        primaryContainer = lerp(bg, fg, 0.16f),
        onPrimaryContainer = fg,
    )
}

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
    val colorScheme = when (readerTheme) {
        ReaderTheme.DARK -> readingColorScheme(ReadingThemes.Dark, dark = true)
        ReaderTheme.SEPIA -> readingColorScheme(ReadingThemes.Sepia)
        ReaderTheme.GREEN -> readingColorScheme(ReadingThemes.Green)
        ReaderTheme.PURPLE -> readingColorScheme(ReadingThemes.Purple)
        ReaderTheme.LIGHT -> readingColorScheme(ReadingThemes.Light)
        null -> if (dark) DarkColorScheme else LightColorScheme
    }
    MaterialTheme(
        colorScheme = colorScheme,
        typography = Typography,
        content = content,
    )
}
