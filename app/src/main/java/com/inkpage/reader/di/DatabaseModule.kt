package com.inkpage.reader.di

import android.content.Context
import androidx.room.Room
import com.inkpage.reader.data.local.InkPageDatabase
import com.inkpage.reader.data.local.dao.BookDao
import com.inkpage.reader.data.local.dao.BookmarkDao
import com.inkpage.reader.data.local.dao.ShelfDao
import dagger.Module
import dagger.Provides
import dagger.hilt.InstallIn
import dagger.hilt.android.qualifiers.ApplicationContext
import dagger.hilt.components.SingletonComponent
import javax.inject.Singleton

@Module
@InstallIn(SingletonComponent::class)
object DatabaseModule {

    @Provides
    @Singleton
    fun provideDatabase(@ApplicationContext context: Context): InkPageDatabase =
        Room.databaseBuilder(context, InkPageDatabase::class.java, InkPageDatabase.NAME)
            .addMigrations(InkPageDatabase.MIGRATION_1_2, InkPageDatabase.MIGRATION_2_3)
            .build()

    @Provides
    fun provideBookDao(db: InkPageDatabase): BookDao = db.bookDao()

    @Provides
    fun provideBookmarkDao(db: InkPageDatabase): BookmarkDao = db.bookmarkDao()

    @Provides
    fun provideShelfDao(db: InkPageDatabase): ShelfDao = db.shelfDao()
}
