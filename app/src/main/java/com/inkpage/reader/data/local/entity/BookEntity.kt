package com.inkpage.reader.data.local.entity

import androidx.room.Entity
import androidx.room.Index
import androidx.room.PrimaryKey

@Entity(
    tableName = "books",
    indices = [Index(value = ["filePath"], unique = true)],
)
data class BookEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0L,
    val title: String,
    val author: String,
    val filePath: String,
    val coverPath: String?,
    /** BookFormat.name */
    val format: String,
    val progress: Float = 0f,
    val locatorJson: String? = null,
    val addedAt: Long,
    val lastOpenedAt: Long = 0L,
    /** 所属子书架 id，未分组为 null */
    val shelfId: Long? = null,
    /** 源文件 SHA-256，用于导入去重；旧数据为 null */
    val fileHash: String? = null,
)
