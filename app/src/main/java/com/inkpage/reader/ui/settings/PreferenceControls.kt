package com.inkpage.reader.ui.settings

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Check
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Slider
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.inkpage.reader.domain.model.LibraryBackgroundMode
import com.inkpage.reader.domain.model.ReaderFontFamily
import com.inkpage.reader.domain.model.ReaderTheme
import com.inkpage.reader.ui.theme.LibraryGradientPresets
import com.inkpage.reader.ui.theme.ReadingThemes

/** 阅读主题色板选择行：亮色 / 羊皮纸 / 豆沙绿 / 暗色。 */
@Composable
fun ThemeSelectorRow(
    selected: ReaderTheme,
    onSelect: (ReaderTheme) -> Unit,
    modifier: Modifier = Modifier,
) {
    Row(
        modifier = modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(16.dp),
    ) {
        ReaderTheme.entries.forEach { theme ->
            val colors = when (theme) {
                ReaderTheme.LIGHT -> ReadingThemes.Light
                ReaderTheme.SEPIA -> ReadingThemes.Sepia
                ReaderTheme.GREEN -> ReadingThemes.Green
                ReaderTheme.PURPLE -> ReadingThemes.Purple
                ReaderTheme.DARK -> ReadingThemes.Dark
            }
            ThemeSwatch(
                background = Color(colors.background),
                text = Color(colors.text),
                selected = theme == selected,
                onClick = { onSelect(theme) },
            )
        }
    }
}

@Composable
private fun ThemeSwatch(
    background: Color,
    text: Color,
    selected: Boolean,
    onClick: () -> Unit,
) {
    val borderColor = if (selected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.outlineVariant
    val borderWidth = if (selected) 2.dp else 1.dp
    Column(
        modifier = Modifier
            .size(44.dp)
            .border(borderWidth, borderColor, CircleShape)
            .padding(3.dp)
            .background(background, CircleShape)
            .clickable(onClick = onClick),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center,
    ) {
        if (selected) {
            Icon(Icons.Default.Check, contentDescription = null, tint = text, modifier = Modifier.size(20.dp))
        } else {
            Text("文", color = text, style = MaterialTheme.typography.bodyMedium)
        }
    }
}

/** 字体族选择（FilterChip 一行）。 */
@Composable
fun FontFamilySelector(
    selected: ReaderFontFamily,
    onSelect: (ReaderFontFamily) -> Unit,
    modifier: Modifier = Modifier,
) {
    Row(
        modifier = modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        ReaderFontFamily.entries.forEach { family ->
            FilterChip(
                selected = family == selected,
                onClick = { onSelect(family) },
                label = { Text(stringResource(family.labelRes)) },
            )
        }
    }
}

/** 书架背景模式选择（FilterChip 横向滚动一行）。 */
@Composable
fun LibraryBackgroundModeSelector(
    selected: LibraryBackgroundMode,
    onSelect: (LibraryBackgroundMode) -> Unit,
    modifier: Modifier = Modifier,
) {
    Row(
        modifier = modifier
            .fillMaxWidth()
            .horizontalScroll(rememberScrollState()),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        LibraryBackgroundMode.entries.forEach { mode ->
            FilterChip(
                selected = mode == selected,
                onClick = { onSelect(mode) },
                label = { Text(stringResource(mode.labelRes)) },
            )
        }
    }
}

/** 书架纯色背景预设色板。 */
val LibraryPresetColors: List<Long> = listOf(
    0xFFFAF7F0, // 纸白
    0xFFF4E8D1, // 羊皮纸
    0xFFCCE8CF, // 豆沙绿
    0xFFDDE4E8, // 青灰
    0xFFF3E0E4, // 藕粉
    0xFF463366, // 黛紫（渐变）
    0xFF14161A, // 墨夜
)

/** 纯色色板选择行。 */
@Composable
fun ColorSwatchRow(
    selectedColor: Long,
    onSelect: (Long) -> Unit,
    modifier: Modifier = Modifier,
) {
    Row(
        modifier = modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(14.dp),
    ) {
        LibraryPresetColors.forEach { argb ->
            val color = Color(argb)
            val selected = argb == selectedColor
            val borderColor = if (selected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.outlineVariant
            // 渐变预设的色圆直接展示渐变效果
            val gradient = LibraryGradientPresets[argb]
            val swatchBackground = if (gradient != null) {
                Modifier.background(Brush.linearGradient(gradient.map { Color(it) }), CircleShape)
            } else {
                Modifier.background(color, CircleShape)
            }
            Box(
                modifier = Modifier
                    .size(40.dp)
                    .border(if (selected) 2.dp else 1.dp, borderColor, CircleShape)
                    .padding(3.dp)
                    .then(swatchBackground)
                    .clickable { onSelect(argb) },
                contentAlignment = Alignment.Center,
            ) {
                if (selected) {
                    // 深色底用白勾，浅色底用黑勾
                    val checkTint = if (color.luminance() < 0.5f) Color.White else Color.Black
                    Icon(Icons.Default.Check, contentDescription = null, tint = checkTint, modifier = Modifier.size(18.dp))
                }
            }
        }
    }
}

/** 带标题与当前值展示的滑杆偏好项。 */
@Composable
fun SliderPreference(
    title: String,
    value: Float,
    valueRange: ClosedFloatingPointRange<Float>,
    onValueChange: (Float) -> Unit,
    modifier: Modifier = Modifier,
    steps: Int = 0,
    valueText: String = "",
) {
    Column(modifier = modifier.fillMaxWidth()) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
        ) {
            Text(title, style = MaterialTheme.typography.bodyLarge)
            if (valueText.isNotEmpty()) {
                Text(
                    valueText,
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }
        Slider(
            value = value,
            onValueChange = onValueChange,
            valueRange = valueRange,
            steps = steps,
        )
    }
}

/** 步进偏好项（如字号：- 100% +）。 */
@Composable
fun StepperPreference(
    title: String,
    valueText: String,
    onDecrease: () -> Unit,
    onIncrease: () -> Unit,
    modifier: Modifier = Modifier,
) {
    Row(
        modifier = modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween,
    ) {
        Text(title, style = MaterialTheme.typography.bodyLarge)
        Row(verticalAlignment = Alignment.CenterVertically) {
            IconButton(onClick = onDecrease) {
                Text("A-", style = MaterialTheme.typography.titleMedium)
            }
            Text(
                valueText,
                style = MaterialTheme.typography.bodyLarge,
                fontWeight = FontWeight.Medium,
            )
            IconButton(onClick = onIncrease) {
                Text("A+", style = MaterialTheme.typography.titleMedium)
            }
        }
    }
}

/** 开关偏好项。 */
@Composable
fun SwitchPreference(
    title: String,
    checked: Boolean,
    onCheckedChange: (Boolean) -> Unit,
    modifier: Modifier = Modifier,
    subtitle: String? = null,
) {
    Row(
        modifier = modifier
            .fillMaxWidth()
            .clickable { onCheckedChange(!checked) }
            .padding(vertical = 4.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween,
    ) {
        Column(modifier = Modifier.weight(1f)) {
            Text(title, style = MaterialTheme.typography.bodyLarge)
            if (subtitle != null) {
                Text(
                    subtitle,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }
        Switch(checked = checked, onCheckedChange = onCheckedChange)
    }
}
