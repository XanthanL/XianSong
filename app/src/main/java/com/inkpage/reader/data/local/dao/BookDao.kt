package com.inkpage.reader.data.local.dao

import androidx.room.Dao
import androidx.room.Delete
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import com.inkpage.reader.data.local.entity.BookEntity
import kotlinx.coroutines.flow.Flow

@Dao
interface BookDao {

    @Query("SELECT * FROM books ORDER BY CASE WHEN lastOpenedAt > 0 THEN lastOpenedAt ELSE addedAt END DESC")
    fun observeAll(): Flow<List<BookEntity>>

    @Query(
        "SELECT * FROM books WHERE title LIKE '%' || :query || '%' OR author LIKE '%' || :query || '%' " +
            "ORDER BY CASE WHEN lastOpenedAt > 0 THEN lastOpenedAt ELSE addedAt END DESC"
    )
    fun search(query: String): Flow<List<BookEntity>>

    @Query("SELECT * FROM books WHERE id = :id")
    suspend fun getById(id: Long): BookEntity?

    @Query("SELECT * FROM books WHERE filePath = :path")
    suspend fun getByPath(path: String): BookEntity?

    @Query("SELECT * FROM books WHERE fileHash = :hash LIMIT 1")
    suspend fun getByHash(hash: String): BookEntity?

    @Query("SELECT * FROM books WHERE fileHash IS NULL")
    suspend fun getAllWithoutHash(): List<BookEntity>

    @Query("UPDATE books SET fileHash = :hash WHERE id = :id")
    suspend fun updateHash(id: Long, hash: String)

    @Query("UPDATE books SET shelfId = :shelfId WHERE id IN (:ids)")
    suspend fun moveToShelf(ids: List<Long>, shelfId: Long?)

    /** 删除书架时，其下书籍回到未分组 */
    @Query("UPDATE books SET shelfId = NULL WHERE shelfId = :shelfId")
    suspend fun clearShelf(shelfId: Long)

    @Insert(onConflict = OnConflictStrategy.IGNORE)
    suspend fun insert(book: BookEntity): Long

    @Delete
    suspend fun delete(book: BookEntity)

    @Query("UPDATE books SET progress = :progress, locatorJson = :locatorJson WHERE id = :id")
    suspend fun updateProgress(id: Long, progress: Float, locatorJson: String)

    @Query("UPDATE books SET lastOpenedAt = :timestamp WHERE id = :id")
    suspend fun updateLastOpened(id: Long, timestamp: Long)
}
