package com.inkpage.reader.data.local.entity

import androidx.room.Entity
import androidx.room.PrimaryKey

/** 用户自建的子书架。 */
@Entity(tableName = "shelves")
data class ShelfEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0L,
    val name: String,
    val createdAt: Long,
    /** 顶栏 chips 的显示顺序，越小越靠前 */
    val sortOrder: Int = 0,
)
