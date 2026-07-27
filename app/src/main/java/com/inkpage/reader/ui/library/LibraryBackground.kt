package com.inkpage.reader.ui.library

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import coil.compose.AsyncImage
import com.inkpage.reader.domain.model.LibraryBackgroundMode
import com.inkpage.reader.domain.model.ReaderPreferences
import com.inkpage.reader.ui.theme.LibraryGradientPresets
import java.io.File

/**
 * 书架页背景层：按偏好渲染自定义图片 / 纯色 / 主题色。
 * 图片背景与阅读页共用同一张（[ReaderPreferences.backgroundImagePath]），
 * 图上叠一层半透明主题色遮罩，保证书名等内容可读。
 */
@Composable
fun LibraryBackgroundLayer(
    prefs: ReaderPreferences,
    modifier: Modifier = Modifier,
) {
    val themeBackground = MaterialTheme.colorScheme.background
    Box(modifier = modifier.fillMaxSize().background(themeBackground)) {
        when (prefs.libraryBackgroundMode) {
            LibraryBackgroundMode.IMAGE -> {
                if (prefs.backgroundImagePath.isNotBlank()) {
                    AsyncImage(
                        model = File(prefs.backgroundImagePath),
                        contentDescription = null,
                        contentScale = ContentScale.Crop,
                        modifier = Modifier.fillMaxSize(),
                    )
                    ImageScrim(themeBackground, prefs.libraryBackgroundDim)
                }
            }
            LibraryBackgroundMode.COLOR -> {
                // 命中渐变预设（如黛紫）时渲染对角渐变，否则纯色铺底
                val gradient = LibraryGradientPresets[prefs.libraryBackgroundColor]
                if (gradient != null) {
                    Box(
                        Modifier
                            .fillMaxSize()
                            .background(Brush.linearGradient(gradient.map { Color(it) })),
                    )
                } else {
                    Box(Modifier.fillMaxSize().background(Color(prefs.libraryBackgroundColor)))
                }
            }
            LibraryBackgroundMode.THEME -> Unit // 主题色已作为底色
        }
    }
}

/** 图片背景上的可读性遮罩，浓度由“背景淡化”偏好控制（0 为原图）。 */
@Composable
private fun ImageScrim(themeBackground: Color, dim: Float) {
    Box(Modifier.fillMaxSize().background(themeBackground.copy(alpha = dim.coerceIn(0f, 1f))))
}
