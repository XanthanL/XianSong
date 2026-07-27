package com.inkpage.reader.domain.model

/**
 * 书签。基于 Readium Locator 的 JSON 表示定位。
 *
 * @param locatorJson 精确定位（Readium Locator 序列化）
 * @param label 章节标题或书签摘要文本
 * @param progress 该书签在全书中的进度 0f..1f
 */
data class Bookmark(
    val id: Long = 0L,
    val bookId: Long,
    val locatorJson: String,
    val label: String,
    val progress: Float,
    val createdAt: Long = System.currentTimeMillis(),
)

/** 目录条目。 */
data class TocEntry(
    val title: String,
    val href: String,
    val depth: Int = 0,
)
