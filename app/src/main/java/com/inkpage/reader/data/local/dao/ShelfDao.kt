package com.inkpage.reader.data.local.dao

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.Query
import com.inkpage.reader.data.local.entity.ShelfEntity
import kotlinx.coroutines.flow.Flow

@Dao
interface ShelfDao {

    @Query("SELECT * FROM shelves ORDER BY sortOrder ASC, createdAt ASC")
    fun observeAll(): Flow<List<ShelfEntity>>

    @Insert
    suspend fun insert(shelf: ShelfEntity): Long

    @Query("SELECT COALESCE(MAX(sortOrder), 0) FROM shelves")
    suspend fun maxOrder(): Int

    @Query("UPDATE shelves SET sortOrder = :order WHERE id = :id")
    suspend fun updateOrder(id: Long, order: Int)

    @Query("UPDATE shelves SET name = :name WHERE id = :id")
    suspend fun rename(id: Long, name: String)

    @Query("DELETE FROM shelves WHERE id = :id")
    suspend fun deleteById(id: Long)
}
