package com.inkpage.reader.data.local

import androidx.room.Database
import androidx.room.RoomDatabase
import androidx.room.migration.Migration
import androidx.sqlite.db.SupportSQLiteDatabase
import com.inkpage.reader.data.local.dao.BookDao
import com.inkpage.reader.data.local.dao.BookmarkDao
import com.inkpage.reader.data.local.dao.ShelfDao
import com.inkpage.reader.data.local.entity.BookEntity
import com.inkpage.reader.data.local.entity.BookmarkEntity
import com.inkpage.reader.data.local.entity.ShelfEntity

@Database(
    entities = [BookEntity::class, BookmarkEntity::class, ShelfEntity::class],
    version = 3,
    exportSchema = false,
)
abstract class InkPageDatabase : RoomDatabase() {
    abstract fun bookDao(): BookDao
    abstract fun bookmarkDao(): BookmarkDao
    abstract fun shelfDao(): ShelfDao

    companion object {
        const val NAME = "inkpage.db"

        /** v1 → v2：books 增加子书架与去重哈希列，新增 shelves 表。 */
        val MIGRATION_1_2 = object : Migration(1, 2) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL("ALTER TABLE books ADD COLUMN shelfId INTEGER DEFAULT NULL")
                db.execSQL("ALTER TABLE books ADD COLUMN fileHash TEXT DEFAULT NULL")
                db.execSQL(
                    "CREATE TABLE IF NOT EXISTS shelves (" +
                        "id INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL, " +
                        "name TEXT NOT NULL, " +
                        "createdAt INTEGER NOT NULL)"
                )
            }
        }

        /** v2 → v3：shelves 增加拖拽排序列。 */
        val MIGRATION_2_3 = object : Migration(2, 3) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL("ALTER TABLE shelves ADD COLUMN sortOrder INTEGER NOT NULL DEFAULT 0")
            }
        }
    }
}
