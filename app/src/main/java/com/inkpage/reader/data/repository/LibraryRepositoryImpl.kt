package com.inkpage.reader.data.repository

import com.inkpage.reader.data.local.dao.BookDao
import com.inkpage.reader.data.local.dao.BookmarkDao
import com.inkpage.reader.data.local.dao.ShelfDao
import com.inkpage.reader.data.local.entity.ShelfEntity
import com.inkpage.reader.data.mapper.toDomain
import com.inkpage.reader.data.mapper.toEntity
import com.inkpage.reader.di.IoDispatcher
import com.inkpage.reader.domain.model.Book
import com.inkpage.reader.domain.model.Bookmark
import com.inkpage.reader.domain.model.Shelf
import com.inkpage.reader.domain.repository.LibraryRepository
import com.inkpage.reader.util.FileHashes
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.withContext
import timber.log.Timber
import java.io.File
import javax.inject.Inject
import javax.inject.Singleton

@Singleton
class LibraryRepositoryImpl @Inject constructor(
    private val bookDao: BookDao,
    private val bookmarkDao: BookmarkDao,
    private val shelfDao: ShelfDao,
    @IoDispatcher private val ioDispatcher: CoroutineDispatcher,
) : LibraryRepository {

    override fun observeBooks(): Flow<List<Book>> =
        bookDao.observeAll().map { list -> list.map { it.toDomain() } }

    override fun searchBooks(query: String): Flow<List<Book>> =
        bookDao.search(query).map { list -> list.map { it.toDomain() } }

    override suspend fun getBook(id: Long): Book? = withContext(ioDispatcher) {
        bookDao.getById(id)?.toDomain()
    }

    override suspend fun addBook(book: Book): Long = withContext(ioDispatcher) {
        bookDao.insert(book.toEntity())
    }

    override suspend fun findByHash(hash: String): Book? = withContext(ioDispatcher) {
        bookDao.getByHash(hash)?.toDomain()
    }

    override suspend fun backfillHashes() = withContext(ioDispatcher) {
        // 旧版本入库的书没存哈希，按内部文件补算（TXT 转换件哈希与源文件不同，无法追溯）
        for (entity in bookDao.getAllWithoutHash()) {
            val hash = FileHashes.sha256(File(entity.filePath)) ?: continue
            bookDao.updateHash(entity.id, hash)
        }
    }

    override suspend fun deleteBook(book: Book) = withContext(ioDispatcher) {
        // 删除内部存储的书籍文件与封面
        runCatching { File(book.filePath).delete() }
            .onFailure { Timber.w(it, "删除书籍文件失败") }
        book.coverPath?.let { path ->
            runCatching { File(path).delete() }
                .onFailure { Timber.w(it, "删除封面失败") }
        }
        bookDao.delete(book.toEntity())
    }

    override suspend fun saveProgress(bookId: Long, progress: Float, locatorJson: String) =
        withContext(ioDispatcher) {
            bookDao.updateProgress(bookId, progress.coerceIn(0f, 1f), locatorJson)
        }

    override suspend fun markOpened(bookId: Long) = withContext(ioDispatcher) {
        bookDao.updateLastOpened(bookId, System.currentTimeMillis())
    }

    override fun observeShelves(): Flow<List<Shelf>> =
        shelfDao.observeAll().map { list -> list.map { it.toDomain() } }

    override suspend fun createShelf(name: String): Long = withContext(ioDispatcher) {
        // 新建的书架排在最后
        shelfDao.insert(
            ShelfEntity(
                name = name,
                createdAt = System.currentTimeMillis(),
                sortOrder = shelfDao.maxOrder() + 1,
            )
        )
    }

    override suspend fun renameShelf(shelfId: Long, name: String) = withContext(ioDispatcher) {
        shelfDao.rename(shelfId, name)
    }

    override suspend fun reorderShelves(orderedIds: List<Long>) = withContext(ioDispatcher) {
        orderedIds.forEachIndexed { index, id -> shelfDao.updateOrder(id, index) }
    }

    override suspend fun deleteShelf(shelfId: Long) = withContext(ioDispatcher) {
        bookDao.clearShelf(shelfId)
        shelfDao.deleteById(shelfId)
    }

    override suspend fun moveBooksToShelf(bookIds: List<Long>, shelfId: Long?) =
        withContext(ioDispatcher) {
            if (bookIds.isNotEmpty()) bookDao.moveToShelf(bookIds, shelfId)
        }

    override fun observeBookmarks(bookId: Long): Flow<List<Bookmark>> =
        bookmarkDao.observeByBook(bookId).map { list -> list.map { it.toDomain() } }

    override suspend fun addBookmark(bookmark: Bookmark): Long = withContext(ioDispatcher) {
        bookmarkDao.insert(bookmark.toEntity())
    }

    override suspend fun deleteBookmark(bookmarkId: Long) = withContext(ioDispatcher) {
        bookmarkDao.deleteById(bookmarkId)
    }
}
