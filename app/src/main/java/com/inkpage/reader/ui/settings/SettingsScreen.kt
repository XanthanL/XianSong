package com.inkpage.reader.ui.settings

import android.app.Activity
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import coil.compose.AsyncImage
import com.inkpage.reader.R
import com.inkpage.reader.domain.model.LibraryBackgroundMode
import com.inkpage.reader.domain.model.ReaderPreferences
import com.inkpage.reader.domain.model.ReadingProgression
import com.inkpage.reader.domain.model.TextAlignment
import com.inkpage.reader.ui.common.swipeToNavigate
import com.inkpage.reader.tts.InstalledPack
import com.inkpage.reader.tts.VoicePackStatus
import com.inkpage.reader.tts.VoicePackType
import com.inkpage.reader.util.AppLanguage
import java.io.File
import kotlin.math.roundToInt

/**
 * 全局设置页：阅读偏好 + TTS 朗读偏好。
 * 与阅读器内快捷设置共用同一份 DataStore 数据源。
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun SettingsScreen(
    onBack: () -> Unit,
    viewModel: SettingsViewModel = hiltViewModel(),
) {
    val prefs by viewModel.readerPreferences.collectAsStateWithLifecycle()
    val ttsPrefs by viewModel.ttsPreferences.collectAsStateWithLifecycle()
    val voicePacks by viewModel.voicePacks.collectAsStateWithLifecycle()
    val selectedVoicePack by viewModel.selectedVoicePack.collectAsStateWithLifecycle()
    val importingVoicePack by viewModel.importingVoicePack.collectAsStateWithLifecycle()
    val snackbarHostState = remember { SnackbarHostState() }

    // 背景图选择器（书架与阅读共用同一张）
    val backgroundImagePicker = rememberLauncherForActivityResult(
        ActivityResultContracts.GetContent()
    ) { uri -> uri?.let(viewModel::setBackgroundImage) }

    // 神经语音包选择器（.tar.bz2，SAF 无法按扩展名过滤，导入时再校验内容）
    val voicePackPicker = rememberLauncherForActivityResult(
        ActivityResultContracts.GetContent()
    ) { uri -> uri?.let(viewModel::importVoicePack) }

    LaunchedEffect(Unit) {
        viewModel.messages.collect { snackbarHostState.showSnackbar(it) }
    }

    Scaffold(
        // 大幅向右滑动返回首页（与首页左滑进入设置对称）
        modifier = Modifier.swipeToNavigate(onSwipeRight = onBack),
        snackbarHost = { SnackbarHost(snackbarHostState) },
        topBar = {
            TopAppBar(
                title = { Text(stringResource(R.string.settings_title)) },
                navigationIcon = {
                    IconButton(onClick = onBack) {
                        Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = stringResource(R.string.common_back))
                    }
                },
            )
        },
    ) { padding ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(padding)
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 24.dp, vertical = 8.dp),
            verticalArrangement = Arrangement.spacedBy(16.dp),
        ) {
            SectionTitle(stringResource(R.string.settings_language))
            LanguageSelectorRow()

            SectionTitle(stringResource(R.string.settings_theme))
            ThemeSelectorRow(
                selected = prefs.theme,
                onSelect = { theme -> viewModel.updateReaderPreferences { it.copy(theme = theme) } },
            )

            SectionTitle(stringResource(R.string.settings_library_bg))
            LibraryBackgroundModeSelector(
                selected = prefs.libraryBackgroundMode,
                onSelect = { mode ->
                    viewModel.updateReaderPreferences { it.copy(libraryBackgroundMode = mode) }
                },
            )
            when (prefs.libraryBackgroundMode) {
                LibraryBackgroundMode.IMAGE -> {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Text(
                            stringResource(R.string.settings_bg_picture),
                            style = MaterialTheme.typography.bodyLarge,
                            modifier = Modifier.weight(1f),
                        )
                        OutlinedButton(onClick = { backgroundImagePicker.launch("image/*") }) {
                            Text(
                                if (prefs.backgroundImagePath.isBlank()) {
                                    stringResource(R.string.common_choose_image)
                                } else {
                                    stringResource(R.string.common_change)
                                }
                            )
                        }
                        if (prefs.backgroundImagePath.isNotBlank()) {
                            TextButton(onClick = viewModel::clearBackgroundImage) {
                                Text(stringResource(R.string.common_remove))
                            }
                        }
                    }
                    Text(
                        stringResource(R.string.settings_bg_shared_hint),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    if (prefs.backgroundImagePath.isNotBlank()) {
                        LibraryDimSlider(prefs = prefs, viewModel = viewModel)
                        // 实时预览：拖动滑杆时遮罩浓度同步变化
                        LibraryImageDimPreview(
                            imagePath = prefs.backgroundImagePath,
                            dim = prefs.libraryBackgroundDim,
                        )
                    }
                }
                LibraryBackgroundMode.COLOR -> {
                    ColorSwatchRow(
                        selectedColor = prefs.libraryBackgroundColor,
                        onSelect = { argb ->
                            viewModel.updateReaderPreferences { it.copy(libraryBackgroundColor = argb) }
                        },
                    )
                }
                LibraryBackgroundMode.THEME -> Unit
            }

            SwitchPreference(
                title = stringResource(R.string.settings_search_bar),
                subtitle = stringResource(R.string.settings_search_bar_subtitle),
                checked = prefs.showLibrarySearchBar,
                onCheckedChange = { v ->
                    viewModel.updateReaderPreferences { it.copy(showLibrarySearchBar = v) }
                },
            )

            SectionTitle(stringResource(R.string.settings_font_family))
            FontFamilySelector(
                selected = prefs.fontFamily,
                onSelect = { family -> viewModel.updateReaderPreferences { it.copy(fontFamily = family) } },
            )

            StepperPreference(
                title = stringResource(R.string.settings_font_size),
                valueText = "${prefs.fontSizePercent}%",
                onDecrease = {
                    viewModel.updateReaderPreferences {
                        it.copy(
                            fontSizePercent = (it.fontSizePercent - 10)
                                .coerceAtLeast(ReaderPreferences.FONT_SIZE_MIN)
                        )
                    }
                },
                onIncrease = {
                    viewModel.updateReaderPreferences {
                        it.copy(
                            fontSizePercent = (it.fontSizePercent + 10)
                                .coerceAtMost(ReaderPreferences.FONT_SIZE_MAX)
                        )
                    }
                },
            )

            SliderPreference(
                title = stringResource(R.string.settings_line_height),
                value = prefs.lineHeight,
                valueRange = ReaderPreferences.LINE_HEIGHT_MIN..ReaderPreferences.LINE_HEIGHT_MAX,
                steps = 14,
                valueText = "%.1f".format(prefs.lineHeight),
                onValueChange = { v -> viewModel.updateReaderPreferences { it.copy(lineHeight = v) } },
            )

            SliderPreference(
                title = stringResource(R.string.settings_page_margins),
                value = prefs.pageMarginsDp.toFloat(),
                valueRange = ReaderPreferences.MARGIN_MIN.toFloat()..ReaderPreferences.MARGIN_MAX.toFloat(),
                steps = 11,
                valueText = "${prefs.pageMarginsDp}dp",
                onValueChange = { v ->
                    viewModel.updateReaderPreferences { it.copy(pageMarginsDp = v.roundToInt()) }
                },
            )

            SliderPreference(
                title = stringResource(R.string.settings_letter_spacing),
                value = prefs.letterSpacing,
                valueRange = 0f..0.5f,
                valueText = "%.2f".format(prefs.letterSpacing),
                onValueChange = { v -> viewModel.updateReaderPreferences { it.copy(letterSpacing = v) } },
            )

            SliderPreference(
                title = stringResource(R.string.settings_paragraph_spacing),
                value = prefs.paragraphSpacing,
                valueRange = 0f..2f,
                valueText = "%.1f".format(prefs.paragraphSpacing),
                onValueChange = { v -> viewModel.updateReaderPreferences { it.copy(paragraphSpacing = v) } },
            )

            SwitchPreference(
                title = stringResource(R.string.settings_justify),
                subtitle = stringResource(R.string.settings_justify_subtitle),
                checked = prefs.textAlignment == TextAlignment.JUSTIFY,
                onCheckedChange = { justify ->
                    viewModel.updateReaderPreferences {
                        it.copy(textAlignment = if (justify) TextAlignment.JUSTIFY else TextAlignment.START)
                    }
                },
            )

            SwitchPreference(
                title = stringResource(R.string.settings_scroll_mode),
                subtitle = stringResource(R.string.settings_scroll_mode_subtitle),
                checked = prefs.progression == ReadingProgression.SCROLL,
                onCheckedChange = { scroll ->
                    viewModel.updateReaderPreferences {
                        it.copy(
                            progression = if (scroll) ReadingProgression.SCROLL
                            else ReadingProgression.PAGINATED
                        )
                    }
                },
            )

            SwitchPreference(
                title = stringResource(R.string.settings_publisher_styles),
                subtitle = stringResource(R.string.settings_publisher_styles_subtitle),
                checked = prefs.publisherStyles,
                onCheckedChange = { v -> viewModel.updateReaderPreferences { it.copy(publisherStyles = v) } },
            )

            SwitchPreference(
                title = stringResource(R.string.settings_keep_screen_on),
                checked = prefs.keepScreenOn,
                onCheckedChange = { v -> viewModel.updateReaderPreferences { it.copy(keepScreenOn = v) } },
            )

            HorizontalDivider()

            SectionTitle(stringResource(R.string.settings_tts_section))
            SwitchPreference(
                title = stringResource(R.string.tts_neural),
                subtitle = stringResource(R.string.tts_neural_subtitle),
                checked = ttsPrefs.neuralVoice,
                onCheckedChange = { v -> viewModel.updateTtsPreferences { it.copy(neuralVoice = v) } },
            )
            if (ttsPrefs.neuralVoice) {
                VoicePackSection(
                    packs = voicePacks,
                    selectedName = selectedVoicePack,
                    importing = importingVoicePack,
                    onImport = { voicePackPicker.launch("*/*") },
                    onSelect = viewModel::selectVoicePack,
                    onDelete = viewModel::deleteVoicePack,
                )
                // 多音色包（Kokoro）才有音色可选；v1.1 共 103 个，超出范围由引擎收拢
                val selectedType = (voicePacks.firstOrNull { it.name == selectedVoicePack }
                    ?.status as? VoicePackStatus.Ready)?.type
                if (selectedType == VoicePackType.KOKORO) {
                    SliderPreference(
                        title = stringResource(R.string.tts_speaker_id),
                        value = ttsPrefs.neuralSpeakerId.toFloat(),
                        valueRange = 0f..102f,
                        valueText = "#${ttsPrefs.neuralSpeakerId}",
                        onValueChange = { v ->
                            viewModel.updateTtsPreferences { it.copy(neuralSpeakerId = v.roundToInt()) }
                        },
                    )
                }
            }
            SliderPreference(
                title = stringResource(R.string.tts_speed),
                value = ttsPrefs.speed,
                valueRange = 0.25f..3f,
                valueText = "%.2fx".format(ttsPrefs.speed),
                onValueChange = { v -> viewModel.updateTtsPreferences { it.copy(speed = v) } },
            )
            // VITS 不支持音调调节，仅系统语音生效
            if (!ttsPrefs.neuralVoice) {
                SliderPreference(
                    title = stringResource(R.string.tts_pitch),
                    value = ttsPrefs.pitch,
                    valueRange = 0.5f..2f,
                    valueText = "%.2f".format(ttsPrefs.pitch),
                    onValueChange = { v -> viewModel.updateTtsPreferences { it.copy(pitch = v) } },
                )
            }
        }
    }
}

@Composable
private fun SectionTitle(text: String) {
    Text(
        text,
        style = MaterialTheme.typography.titleSmall,
        color = MaterialTheme.colorScheme.primary,
    )
}

/** 界面语言选择：跟随系统 / 中文 / English，切换后重建 Activity 立即生效。 */
@Composable
private fun LanguageSelectorRow() {
    val context = LocalContext.current
    val current = AppLanguage.get(context)
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        listOf(
            AppLanguage.SYSTEM to stringResource(R.string.settings_language_system),
            AppLanguage.ZH to "中文",
            AppLanguage.EN to "English",
        ).forEach { (value, label) ->
            FilterChip(
                selected = current == value,
                onClick = {
                    if (current != value) {
                        AppLanguage.set(context, value)
                        (context as? Activity)?.recreate()
                    }
                },
                label = { Text(label) },
            )
        }
    }
}

/** 语音包区块：多包共存，单选切换，逐包删除（VITS/Matcha/Kokoro）。 */
@Composable
private fun VoicePackSection(
    packs: List<InstalledPack>,
    selectedName: String?,
    importing: Boolean,
    onImport: () -> Unit,
    onSelect: (String) -> Unit,
    onDelete: (String) -> Unit,
) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween,
    ) {
        Column(modifier = Modifier.weight(1f)) {
            Text(stringResource(R.string.tts_voice_pack), style = MaterialTheme.typography.bodyLarge)
            if (packs.isEmpty()) {
                Text(
                    stringResource(R.string.tts_voice_pack_hint),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }
        if (importing) {
            Text(stringResource(R.string.tts_importing), style = MaterialTheme.typography.bodyMedium)
        } else {
            TextButton(onClick = onImport) { Text(stringResource(R.string.common_import)) }
        }
    }
    packs.forEach { pack ->
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            RadioButton(
                selected = pack.name == selectedName,
                onClick = { onSelect(pack.name) },
                // 缺声码器的包不可选用（选了也无法建引擎）
                enabled = pack.status is VoicePackStatus.Ready,
            )
            Column(modifier = Modifier.weight(1f)) {
                Text(pack.name, style = MaterialTheme.typography.bodyMedium)
                Text(
                    text = when (val s = pack.status) {
                        is VoicePackStatus.Ready -> when (s.type) {
                            VoicePackType.VITS -> stringResource(R.string.tts_pack_type_vits)
                            VoicePackType.MATCHA -> stringResource(R.string.tts_pack_type_matcha)
                            VoicePackType.KOKORO -> stringResource(R.string.tts_pack_type_kokoro)
                        }
                        VoicePackStatus.NeedVocoder -> stringResource(R.string.tts_need_vocoder)
                    },
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            TextButton(onClick = { onDelete(pack.name) }) {
                Text(stringResource(R.string.common_delete))
            }
        }
    }
}

/** 背景淡化滑杆：0% 为原图，越大越接近主题底色。 */
@Composable
private fun LibraryDimSlider(
    prefs: ReaderPreferences,
    viewModel: SettingsViewModel,
) {
    SliderPreference(
        title = stringResource(R.string.settings_bg_dim),
        value = prefs.libraryBackgroundDim,
        valueRange = ReaderPreferences.LIB_DIM_MIN..ReaderPreferences.LIB_DIM_MAX,
        valueText = "${(prefs.libraryBackgroundDim * 100).roundToInt()}%",
        onValueChange = { v ->
            viewModel.updateReaderPreferences { it.copy(libraryBackgroundDim = v) }
        },
    )
}

/** 自定义背景图实时预览：与书架背景层同样叠加主题色遮罩。 */
@Composable
private fun LibraryImageDimPreview(
    imagePath: String,
    dim: Float,
) {
    Box(
        modifier = Modifier
            .fillMaxWidth()
            .height(120.dp)
            .clip(RoundedCornerShape(12.dp)),
    ) {
        AsyncImage(
            model = File(imagePath),
            contentDescription = stringResource(R.string.settings_bg_preview),
            contentScale = ContentScale.Crop,
            modifier = Modifier.fillMaxSize(),
        )
        Box(
            Modifier
                .fillMaxSize()
                .background(MaterialTheme.colorScheme.background.copy(alpha = dim.coerceIn(0f, 1f))),
        )
    }
}
