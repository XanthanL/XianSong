package com.inkpage.reader.domain.repository

import com.inkpage.reader.domain.model.Book
import com.inkpage.reader.domain.model.Bookmark
import com.inkpage.reader.domain.model.Shelf
import kotlinx.coroutines.flow.Flow

/** 书架数据仓库。 */
interface LibraryRepository {

    /** 全部书籍，按最近打开时间倒序。 */
    fun observeBooks(): Flow<List<Book>>

    /** 按书名/作者模糊搜索。 */
    fun searchBooks(query: String): Flow<List<Book>>

    suspend fun getBook(id: Long): Book?

    /** 入库，返回新书 id。 */
    suspend fun addBook(book: Book): Long

    /** 按源文件哈希查重，命中返回已入库的书。 */
    suspend fun findByHash(hash: String): Book?

    /** 为旧数据补算源文件哈希（去重前调用一次）。 */
    suspend fun backfillHashes()

    /** 删除书籍（含内部存储的文件与封面）。 */
    suspend fun deleteBook(book: Book)

    /** 更新阅读进度与续读定位。 */
    suspend fun saveProgress(bookId: Long, progress: Float, locatorJson: String)

    suspend fun markOpened(bookId: Long)

    // ---- 子书架 ----
    fun observeShelves(): Flow<List<Shelf>>

    /** 新建子书架，返回 id。 */
    suspend fun createShelf(name: String): Long

    suspend fun renameShelf(shelfId: Long, name: String)

    /** 按给定 id 顺序重排子书架。 */
    suspend fun reorderShelves(orderedIds: List<Long>)

    /** 删除子书架，其下书籍回到未分组。 */
    suspend fun deleteShelf(shelfId: Long)

    /** 把一批书移到子书架（null = 移出分组）。 */
    suspend fun moveBooksToShelf(bookIds: List<Long>, shelfId: Long?)

    // ---- 书签 ----
    fun observeBookmarks(bookId: Long): Flow<List<Bookmark>>

    suspend fun addBookmark(bookmark: Bookmark): Long

    suspend fun deleteBookmark(bookmarkId: Long)
}
