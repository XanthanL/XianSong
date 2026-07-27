package com.inkpage.reader.domain.model

/**
 * 书架中的一本书。
 *
 * @param id 数据库主键
 * @param title 书名
 * @param author 作者
 * @param filePath 应用内部存储的书籍文件绝对路径
 * @param coverPath 封面图片本地路径，可为空
 * @param format 电子书格式
 * @param progress 阅读进度 0f..1f
 * @param locatorJson Readium Locator 的 JSON 序列化，用于断点续读，可为空
 * @param addedAt 加入书架的时间戳（毫秒）
 * @param lastOpenedAt 最近一次打开的时间戳（毫秒），未打开为 0
 * @param shelfId 所属子书架 id，未分组为 null
 * @param fileHash 源文件 SHA-256，用于导入去重，旧数据可为 null
 */
data class Book(
    val id: Long = 0L,
    val title: String,
    val author: String,
    val filePath: String,
    val coverPath: String?,
    val format: BookFormat,
    val progress: Float = 0f,
    val locatorJson: String? = null,
    val addedAt: Long = System.currentTimeMillis(),
    val lastOpenedAt: Long = 0L,
    val shelfId: Long? = null,
    val fileHash: String? = null,
)
