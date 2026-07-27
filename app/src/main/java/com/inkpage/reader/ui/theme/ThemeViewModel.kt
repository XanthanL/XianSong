package com.inkpage.reader.ui.theme

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.inkpage.reader.domain.model.ReaderTheme
import com.inkpage.reader.domain.repository.PreferencesRepository
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import javax.inject.Inject

/**
 * 全局主题状态：让书架等页面的背景色跟随阅读主题。
 */
@HiltViewModel
class ThemeViewModel @Inject constructor(
    preferencesRepository: PreferencesRepository,
) : ViewModel() {

    val readerTheme: StateFlow<ReaderTheme> =
        preferencesRepository.readerPreferences
            .map { it.theme }
            .stateIn(viewModelScope, SharingStarted.Eagerly, ReaderTheme.LIGHT)
}
