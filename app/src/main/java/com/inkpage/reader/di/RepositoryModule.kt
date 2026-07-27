package com.inkpage.reader.di

import com.inkpage.reader.data.preferences.PreferencesRepositoryImpl
import com.inkpage.reader.data.repository.LibraryRepositoryImpl
import com.inkpage.reader.domain.repository.LibraryRepository
import com.inkpage.reader.domain.repository.PreferencesRepository
import dagger.Binds
import dagger.Module
import dagger.hilt.InstallIn
import dagger.hilt.components.SingletonComponent
import javax.inject.Singleton

@Module
@InstallIn(SingletonComponent::class)
abstract class RepositoryModule {

    @Binds
    @Singleton
    abstract fun bindLibraryRepository(impl: LibraryRepositoryImpl): LibraryRepository

    @Binds
    @Singleton
    abstract fun bindPreferencesRepository(impl: PreferencesRepositoryImpl): PreferencesRepository
}
