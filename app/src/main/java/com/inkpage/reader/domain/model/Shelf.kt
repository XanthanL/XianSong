package com.inkpage.reader.domain.model

/** 用户自建的子书架。 */
data class Shelf(
    val id: Long = 0L,
    val name: String,
    val createdAt: Long = System.currentTimeMillis(),
    /** 顶栏 chips 的显示顺序，越小越靠前 */
    val sortOrder: Int = 0,
)
