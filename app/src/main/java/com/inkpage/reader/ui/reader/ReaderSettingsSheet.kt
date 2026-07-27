package com.inkpage.reader.ui.reader

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import com.inkpage.reader.R
import com.inkpage.reader.domain.model.ReaderPreferences
import com.inkpage.reader.domain.model.ReadingProgression
import com.inkpage.reader.ui.settings.FontFamilySelector
import com.inkpage.reader.ui.settings.SliderPreference
import com.inkpage.reader.ui.settings.StepperPreference
import com.inkpage.reader.ui.settings.SwitchPreference
import com.inkpage.reader.ui.settings.ThemeSelectorRow
import kotlin.math.roundToInt

/**
 * 阅读器内快捷设置面板内容（放入 ModalBottomSheet 中）。
 * 修改即写入 DataStore，并由 [ReaderNavigatorHost] 实时应用到渲染。
 */
@Composable
fun ReaderSettingsSheetContent(
    preferences: ReaderPreferences,
    onUpdate: ((ReaderPreferences) -> ReaderPreferences) -> Unit,
    onPickBackgroundImage: () -> Unit,
    onClearBackgroundImage: () -> Unit,
    modifier: Modifier = Modifier,
) {
    Column(
        modifier = modifier
            .fillMaxWidth()
            .verticalScroll(rememberScrollState())
            .padding(horizontal = 24.dp)
            .navigationBarsPadding(),
        verticalArrangement = Arrangement.spacedBy(16.dp),
    ) {
        Text(
            stringResource(R.string.reader_settings),
            style = MaterialTheme.typography.titleMedium,
        )

        ThemeSelectorRow(
            selected = preferences.theme,
            onSelect = { theme -> onUpdate { it.copy(theme = theme) } },
        )

        FontFamilySelector(
            selected = preferences.fontFamily,
            onSelect = { family -> onUpdate { it.copy(fontFamily = family) } },
        )

        StepperPreference(
            title = stringResource(R.string.settings_font_size),
            valueText = "${preferences.fontSizePercent}%",
            onDecrease = {
                onUpdate {
                    it.copy(
                        fontSizePercent = (it.fontSizePercent - 10)
                            .coerceAtLeast(ReaderPreferences.FONT_SIZE_MIN)
                    )
                }
            },
            onIncrease = {
                onUpdate {
                    it.copy(
                        fontSizePercent = (it.fontSizePercent + 10)
                            .coerceAtMost(ReaderPreferences.FONT_SIZE_MAX)
                    )
                }
            },
        )

        SliderPreference(
            title = stringResource(R.string.settings_line_height),
            value = preferences.lineHeight,
            valueRange = ReaderPreferences.LINE_HEIGHT_MIN..ReaderPreferences.LINE_HEIGHT_MAX,
            steps = 14,
            valueText = "%.1f".format(preferences.lineHeight),
            onValueChange = { v -> onUpdate { it.copy(lineHeight = v) } },
        )

        SliderPreference(
            title = stringResource(R.string.settings_page_margins),
            value = preferences.pageMarginsDp.toFloat(),
            valueRange = ReaderPreferences.MARGIN_MIN.toFloat()..ReaderPreferences.MARGIN_MAX.toFloat(),
            steps = 11,
            valueText = "${preferences.pageMarginsDp}dp",
            onValueChange = { v -> onUpdate { it.copy(pageMarginsDp = v.roundToInt()) } },
        )

        SwitchPreference(
            title = stringResource(R.string.settings_scroll_mode),
            checked = preferences.progression == ReadingProgression.SCROLL,
            onCheckedChange = { scroll ->
                onUpdate {
                    it.copy(
                        progression = if (scroll) ReadingProgression.SCROLL
                        else ReadingProgression.PAGINATED
                    )
                }
            },
        )

        SliderPreference(
            title = stringResource(R.string.settings_brightness),
            value = if (preferences.brightness < 0f) 0.5f else preferences.brightness,
            valueRange = 0.02f..1f,
            valueText = if (preferences.brightness < 0f) stringResource(R.string.common_system)
            else "${(preferences.brightness * 100).roundToInt()}%",
            onValueChange = { v -> onUpdate { it.copy(brightness = v) } },
        )

        SwitchPreference(
            title = stringResource(R.string.settings_brightness_follow_system),
            checked = preferences.brightness < 0f,
            onCheckedChange = { follow ->
                onUpdate { it.copy(brightness = if (follow) -1f else 0.5f) }
            },
        )

        // 自定义背景图：以半透明纹理叠加在正文上
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(
                stringResource(R.string.settings_bg_image),
                style = MaterialTheme.typography.bodyLarge,
                modifier = Modifier.weight(1f),
            )
            OutlinedButton(onClick = onPickBackgroundImage) {
                Text(
                    if (preferences.backgroundImagePath.isBlank()) {
                        stringResource(R.string.common_choose_image)
                    } else {
                        stringResource(R.string.common_change)
                    }
                )
            }
            if (preferences.backgroundImagePath.isNotBlank()) {
                TextButton(onClick = onClearBackgroundImage) {
                    Text(stringResource(R.string.common_remove))
                }
            }
        }

        if (preferences.backgroundImagePath.isNotBlank()) {
            SliderPreference(
                title = stringResource(R.string.settings_bg_image_alpha),
                value = preferences.backgroundImageAlpha,
                valueRange = ReaderPreferences.BG_ALPHA_MIN..ReaderPreferences.BG_ALPHA_MAX,
                valueText = "${(preferences.backgroundImageAlpha * 100).roundToInt()}%",
                onValueChange = { v -> onUpdate { it.copy(backgroundImageAlpha = v) } },
            )
        }
    }
}
