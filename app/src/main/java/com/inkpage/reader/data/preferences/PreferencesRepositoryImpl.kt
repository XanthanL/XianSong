package com.inkpage.reader.data.preferences

import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.floatPreferencesKey
import androidx.datastore.preferences.core.intPreferencesKey
import androidx.datastore.preferences.core.longPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey
import com.inkpage.reader.domain.model.LibraryBackgroundMode
import com.inkpage.reader.domain.model.ReaderFontFamily
import com.inkpage.reader.domain.model.ReaderPreferences
import com.inkpage.reader.domain.model.ReaderTheme
import com.inkpage.reader.domain.model.ReadingProgression
import com.inkpage.reader.domain.model.TextAlignment
import com.inkpage.reader.domain.model.TtsPreferences
import com.inkpage.reader.domain.repository.PreferencesRepository
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map
import javax.inject.Inject
import javax.inject.Singleton

/**
 * 基于 DataStore Preferences 的偏好设置存储实现。
 */
@Singleton
class PreferencesRepositoryImpl @Inject constructor(
    private val dataStore: DataStore<Preferences>,
) : PreferencesRepository {

    private object Keys {
        val PREFS_VERSION = intPreferencesKey("prefs_version")
        val THEME = stringPreferencesKey("reader_theme")
        val FONT_FAMILY = stringPreferencesKey("reader_font_family")
        val FONT_SIZE = intPreferencesKey("reader_font_size")
        val LINE_HEIGHT = floatPreferencesKey("reader_line_height")
        val MARGINS = intPreferencesKey("reader_margins")
        val LETTER_SPACING = floatPreferencesKey("reader_letter_spacing")
        val PARAGRAPH_SPACING = floatPreferencesKey("reader_paragraph_spacing")
        val PROGRESSION = stringPreferencesKey("reader_progression")
        val TEXT_ALIGN = stringPreferencesKey("reader_text_align")
        val BRIGHTNESS = floatPreferencesKey("reader_brightness")
        val KEEP_SCREEN_ON = booleanPreferencesKey("reader_keep_screen_on")
        val PUBLISHER_STYLES = booleanPreferencesKey("reader_publisher_styles")
        val FOLLOW_SYSTEM_DARK = booleanPreferencesKey("reader_follow_system_dark")
        val BG_IMAGE = stringPreferencesKey("reader_bg_image")
        val BG_ALPHA = floatPreferencesKey("reader_bg_alpha")
        val LIB_BG_MODE = stringPreferencesKey("library_bg_mode")
        val LIB_BG_COLOR = longPreferencesKey("library_bg_color")
        val LIB_BG_DIM = floatPreferencesKey("library_bg_dim")
        val LIB_SHOW_SEARCH = booleanPreferencesKey("library_show_search")

        val TTS_SPEED = floatPreferencesKey("tts_speed")
        val TTS_PITCH = floatPreferencesKey("tts_pitch")
        val TTS_VOICE = stringPreferencesKey("tts_voice")
        val TTS_LANG = stringPreferencesKey("tts_lang")
        val TTS_NEURAL = booleanPreferencesKey("tts_neural")
        val TTS_NEURAL_SID = intPreferencesKey("tts_neural_sid")
    }

    override val readerPreferences: Flow<ReaderPreferences> = dataStore.data.map { p -> readFrom(p) }

    override val ttsPreferences: Flow<TtsPreferences> = dataStore.data.map { p ->
        TtsPreferences(
            speed = p[Keys.TTS_SPEED] ?: 1.0f,
            pitch = p[Keys.TTS_PITCH] ?: 1.0f,
            voiceId = p[Keys.TTS_VOICE] ?: "",
            languageTag = p[Keys.TTS_LANG] ?: "",
            neuralVoice = p[Keys.TTS_NEURAL] ?: true,
            neuralSpeakerId = p[Keys.TTS_NEURAL_SID] ?: 0,
        )
    }

    override suspend fun updateReaderPreferences(transform: (ReaderPreferences) -> ReaderPreferences) {
        dataStore.edit { prefs ->
            val current = readFrom(prefs)
            val updated = transform(current)
            prefs[Keys.THEME] = updated.theme.name
            prefs[Keys.FONT_FAMILY] = updated.fontFamily.name
            prefs[Keys.FONT_SIZE] = updated.fontSizePercent
            prefs[Keys.LINE_HEIGHT] = updated.lineHeight
            prefs[Keys.MARGINS] = updated.pageMarginsDp
            prefs[Keys.LETTER_SPACING] = updated.letterSpacing
            prefs[Keys.PARAGRAPH_SPACING] = updated.paragraphSpacing
            prefs[Keys.PROGRESSION] = updated.progression.name
            prefs[Keys.TEXT_ALIGN] = updated.textAlignment.name
            prefs[Keys.BRIGHTNESS] = updated.brightness
            prefs[Keys.KEEP_SCREEN_ON] = updated.keepScreenOn
            prefs[Keys.PUBLISHER_STYLES] = updated.publisherStyles
            prefs[Keys.FOLLOW_SYSTEM_DARK] = updated.followSystemDarkTheme
            prefs[Keys.BG_IMAGE] = updated.backgroundImagePath
            prefs[Keys.BG_ALPHA] = updated.backgroundImageAlpha
            prefs[Keys.LIB_BG_MODE] = updated.libraryBackgroundMode.name
            prefs[Keys.LIB_BG_COLOR] = updated.libraryBackgroundColor
            prefs[Keys.LIB_BG_DIM] = updated.libraryBackgroundDim
            prefs[Keys.LIB_SHOW_SEARCH] = updated.showLibrarySearchBar
        }
    }

    override suspend fun migrate() {
        dataStore.edit { p ->
            if (p[Keys.PREFS_VERSION] == PREFS_VERSION) return@edit
            // 旧默认 0.14em 字距把汉字拆散，1.5 行距对长段偏紧；只修正仍是旧默认值的情况
            if (p[Keys.LETTER_SPACING] == 0.14f) p[Keys.LETTER_SPACING] = 0.04f
            if (p[Keys.LINE_HEIGHT] == 1.5f) p[Keys.LINE_HEIGHT] = 1.65f
            p[Keys.BG_ALPHA]?.let { old ->
                p[Keys.BG_ALPHA] = if (old == 0.22f) 0.1f else old.coerceAtMost(0.3f)
            }
            // 0.95 是上一版的默认语速（放慢后颗粒感更明显）；只修正仍是该默认值的情况
            if (p[Keys.TTS_SPEED] == 0.95f) p[Keys.TTS_SPEED] = 1.0f
            p[Keys.PREFS_VERSION] = PREFS_VERSION
        }
    }

    override suspend fun updateTtsPreferences(transform: (TtsPreferences) -> TtsPreferences) {
        dataStore.edit { prefs ->
            val current = TtsPreferences(
                speed = prefs[Keys.TTS_SPEED] ?: 1.0f,
                pitch = prefs[Keys.TTS_PITCH] ?: 1.0f,
                voiceId = prefs[Keys.TTS_VOICE] ?: "",
                languageTag = prefs[Keys.TTS_LANG] ?: "",
                neuralVoice = prefs[Keys.TTS_NEURAL] ?: true,
                neuralSpeakerId = prefs[Keys.TTS_NEURAL_SID] ?: 0,
            )
            val updated = transform(current)
            prefs[Keys.TTS_SPEED] = updated.speed
            prefs[Keys.TTS_PITCH] = updated.pitch
            prefs[Keys.TTS_VOICE] = updated.voiceId
            prefs[Keys.TTS_LANG] = updated.languageTag
            prefs[Keys.TTS_NEURAL] = updated.neuralVoice
            prefs[Keys.TTS_NEURAL_SID] = updated.neuralSpeakerId
        }
    }

    private fun readFrom(p: Preferences): ReaderPreferences = ReaderPreferences(
        theme = p[Keys.THEME]?.let { enumOrNull<ReaderTheme>(it) } ?: ReaderTheme.PURPLE,
        fontFamily = p[Keys.FONT_FAMILY]?.let { enumOrNull<ReaderFontFamily>(it) } ?: ReaderFontFamily.SERIF,
        fontSizePercent = p[Keys.FONT_SIZE] ?: 140,
        lineHeight = p[Keys.LINE_HEIGHT] ?: 1.65f,
        pageMarginsDp = p[Keys.MARGINS] ?: 24,
        letterSpacing = p[Keys.LETTER_SPACING] ?: 0.04f,
        paragraphSpacing = p[Keys.PARAGRAPH_SPACING] ?: 0.5f,
        progression = p[Keys.PROGRESSION]?.let { enumOrNull<ReadingProgression>(it) } ?: ReadingProgression.PAGINATED,
        textAlignment = p[Keys.TEXT_ALIGN]?.let { enumOrNull<TextAlignment>(it) } ?: TextAlignment.JUSTIFY,
        brightness = p[Keys.BRIGHTNESS] ?: -1f,
        keepScreenOn = p[Keys.KEEP_SCREEN_ON] ?: true,
        publisherStyles = p[Keys.PUBLISHER_STYLES] ?: false,
        followSystemDarkTheme = p[Keys.FOLLOW_SYSTEM_DARK] ?: false,
        backgroundImagePath = p[Keys.BG_IMAGE] ?: "",
        backgroundImageAlpha = p[Keys.BG_ALPHA] ?: 0.1f,
        libraryBackgroundMode = p[Keys.LIB_BG_MODE]?.let { enumOrNull<LibraryBackgroundMode>(it) }
            ?: LibraryBackgroundMode.THEME,
        libraryBackgroundColor = p[Keys.LIB_BG_COLOR] ?: 0xFFF4E8D1,
        libraryBackgroundDim = p[Keys.LIB_BG_DIM] ?: 0.25f,
        showLibrarySearchBar = p[Keys.LIB_SHOW_SEARCH] ?: false,
    )

    private inline fun <reified T : Enum<T>> enumOrNull(name: String): T? =
        runCatching { enumValueOf<T>(name) }.getOrNull()

    private companion object {
        const val PREFS_VERSION = 2
    }
}
