package com.inkpage.reader.domain.repository

import com.inkpage.reader.domain.model.ReaderPreferences
import com.inkpage.reader.domain.model.TtsPreferences
import kotlinx.coroutines.flow.Flow

/** 用户偏好设置仓库（DataStore 持久化）。 */
interface PreferencesRepository {

    val readerPreferences: Flow<ReaderPreferences>

    val ttsPreferences: Flow<TtsPreferences>

    suspend fun updateReaderPreferences(transform: (ReaderPreferences) -> ReaderPreferences)

    suspend fun updateTtsPreferences(transform: (TtsPreferences) -> TtsPreferences)

    /** 一次性迁移旧版默认值；已由用户手动调过的值不动。 */
    suspend fun migrate()
}
