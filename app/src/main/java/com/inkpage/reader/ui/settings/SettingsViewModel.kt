package com.inkpage.reader.ui.settings

import android.content.Context
import android.net.Uri
import androidx.annotation.StringRes
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.inkpage.reader.R
import com.inkpage.reader.data.preferences.BackgroundImageStore
import com.inkpage.reader.domain.model.LibraryBackgroundMode
import com.inkpage.reader.domain.model.ReaderPreferences
import com.inkpage.reader.domain.model.TtsPreferences
import com.inkpage.reader.domain.repository.PreferencesRepository
import com.inkpage.reader.tts.NeuralTts
import com.inkpage.reader.tts.VoicePackManager
import com.inkpage.reader.util.AppLanguage
import dagger.hilt.android.lifecycle.HiltViewModel
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import javax.inject.Inject

@HiltViewModel
class SettingsViewModel @Inject constructor(
    @ApplicationContext private val appContext: Context,
    private val preferencesRepository: PreferencesRepository,
    private val backgroundImageStore: BackgroundImageStore,
    private val voicePackManager: VoicePackManager,
    private val neuralTts: NeuralTts,
) : ViewModel() {

    /** 一次性提示消息（Snackbar）。 */
    private val _messages = MutableSharedFlow<String>(extraBufferCapacity = 2)
    val messages: SharedFlow<String> = _messages.asSharedFlow()

    /** 按应用界面语言取提示文案（applicationContext 不随 Activity 语言重建）。 */
    private fun localized(@StringRes resId: Int, vararg args: Any): String =
        AppLanguage.wrap(appContext).getString(resId, *args)

    /** melo 语音包是否已导入 */
    private val _voicePackInstalled = MutableStateFlow(voicePackManager.isMeloInstalled())
    val voicePackInstalled: StateFlow<Boolean> = _voicePackInstalled.asStateFlow()

    /** 语音包导入进行中（解压约 170MB，需要一会儿） */
    private val _importingVoicePack = MutableStateFlow(false)
    val importingVoicePack: StateFlow<Boolean> = _importingVoicePack.asStateFlow()

    val readerPreferences: StateFlow<ReaderPreferences> =
        preferencesRepository.readerPreferences
            .stateIn(viewModelScope, SharingStarted.Eagerly, ReaderPreferences())

    val ttsPreferences: StateFlow<TtsPreferences> =
        preferencesRepository.ttsPreferences
            .stateIn(viewModelScope, SharingStarted.Eagerly, TtsPreferences())

    fun updateReaderPreferences(transform: (ReaderPreferences) -> ReaderPreferences) {
        viewModelScope.launch { preferencesRepository.updateReaderPreferences(transform) }
    }

    fun updateTtsPreferences(transform: (TtsPreferences) -> TtsPreferences) {
        viewModelScope.launch { preferencesRepository.updateTtsPreferences(transform) }
    }

    /** 导入 melo 神经语音包（.tar.bz2），成功后下次朗读生效。 */
    fun importVoicePack(uri: Uri) {
        if (_importingVoicePack.value) return
        viewModelScope.launch {
            _importingVoicePack.value = true
            val result = voicePackManager.importMelo(uri)
            _importingVoicePack.value = false
            _voicePackInstalled.value = voicePackManager.isMeloInstalled()
            result.onSuccess {
                // 释放旧引擎，下次朗读用新语音包重建
                withContext(Dispatchers.IO) { neuralTts.release() }
                _messages.emit(localized(R.string.tts_import_success))
            }.onFailure {
                _messages.emit(localized(R.string.tts_import_failed, it.message.orEmpty()))
            }
        }
    }

    /** 删除已导入语音包，回退系统语音。 */
    fun deleteVoicePack() {
        viewModelScope.launch {
            voicePackManager.deleteMelo()
            withContext(Dispatchers.IO) { neuralTts.release() }
            _voicePackInstalled.value = false
            _messages.emit(localized(R.string.tts_pack_deleted))
        }
    }

    /** 导入用户自选图片作为背景（书架与阅读共用），并切换到自定义图片模式。 */
    fun setBackgroundImage(uri: Uri) {
        viewModelScope.launch {
            val path = backgroundImageStore.import(uri)
            if (path == null) {
                _messages.emit(localized(R.string.bg_image_failed))
                return@launch
            }
            preferencesRepository.updateReaderPreferences {
                it.copy(
                    libraryBackgroundMode = LibraryBackgroundMode.IMAGE,
                    backgroundImagePath = path,
                )
            }
        }
    }

    /** 移除自定义背景图（书架与阅读同时移除），书架回退到跟随主题。 */
    fun clearBackgroundImage() {
        viewModelScope.launch {
            backgroundImageStore.clear()
            preferencesRepository.updateReaderPreferences {
                it.copy(
                    libraryBackgroundMode = LibraryBackgroundMode.THEME,
                    backgroundImagePath = "",
                )
            }
        }
    }
}
