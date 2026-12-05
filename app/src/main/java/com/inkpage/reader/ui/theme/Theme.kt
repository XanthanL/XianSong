package com.inkpage.reader.ui.theme

import android.provider.Settings
import androidx.compose.animation.core.CubicBezierEasing
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.graphics.Color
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
