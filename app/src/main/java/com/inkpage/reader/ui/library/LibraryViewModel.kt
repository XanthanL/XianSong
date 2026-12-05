package com.inkpage.reader.ui.library

import android.net.Uri
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.inkpage.reader.domain.model.Book
import com.inkpage.reader.domain.model.ReaderPreferences
import com.inkpage.reader.domain.model.Shelf
import com.inkpage.reader.domain.repository.LibraryRepository
import com.inkpage.reader.domain.repository.PreferencesRepository
import com.inkpage.reader.readerengine.BookImporter
import com.inkpage.reader.readerengine.DeviceBookScanner
import com.inkpage.reader.readerengine.ImportResult
import com.inkpage.reader.readerengine.ScannedBook
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import javax.inject.Inject

/** 导入批次进度（0/0 表示空闲）。 */
data class ImportProgress(val done: Int = 0, val total: Int = 0) {
    val running: Boolean get() = total > 0
}

/** 书架界面状态。 */
data class LibraryUiState(
    val books: List<Book> = emptyList(),
    val query: String = "",
    val importProgress: ImportProgress = ImportProgress(),
    val isGridLayout: Boolean = true,
    /** 全部子书架 */
    val shelves: List<Shelf> = emptyList(),
    /** 当前查看的子书架 id，null = 全部 */
    val currentShelfId: Long? = null,
    /** 多选模式下已勾选的书籍 id；空集合 = 未处于多选模式 */
    val selectedIds: Set<Long> = emptySet(),
) {
    val selectionMode: Boolean get() = selectedIds.isNotEmpty()
}

/** 一次性事件（Snackbar 提示等）。 */
sealed interface LibraryEvent {
    data class ImportFinished(
        val successCount: Int,
        val failCount: Int,
        val duplicateCount: Int,
    ) : LibraryEvent

    data class BooksDeleted(val count: Int) : LibraryEvent

    data class BooksMoved(val count: Int, val shelfName: String?) : LibraryEvent
}

/** “导入书籍”面板状态：设备扫描进度与结果。 */
data class ImportSheetState(
    val visible: Boolean = false,
    val scanning: Boolean = false,
    /** 是否已完成过一次扫描（用于区分“未扫”与“扫到 0 本”） */
    val scanned: Boolean = false,
    val results: List<ScannedBook> = emptyList(),
)

@OptIn(ExperimentalCoroutinesApi::class)
@HiltViewModel
class LibraryViewModel @Inject constructor(
    private val libraryRepository: LibraryRepository,
    private val bookImporter: BookImporter,
    private val deviceBookScanner: DeviceBookScanner,
    preferencesRepository: PreferencesRepository,
) : ViewModel() {

    /** 书架背景等展示相关的全局阅读偏好。 */
    val readerPreferences: StateFlow<ReaderPreferences> =
        preferencesRepository.readerPreferences
            .stateIn(viewModelScope, SharingStarted.Eagerly, ReaderPreferences())

    private val query = MutableStateFlow("")
    private val importProgress = MutableStateFlow(ImportProgress())
    private val isGridLayout = MutableStateFlow(true)
    private val currentShelfId = MutableStateFlow<Long?>(null)
    private val selectedIds = MutableStateFlow<Set<Long>>(emptySet())

    private val booksFlow = query.flatMapLatest { q ->
        if (q.isBlank()) libraryRepository.observeBooks() else libraryRepository.searchBooks(q.trim())
    }

    val uiState: StateFlow<LibraryUiState> =
        combine(
            combine(booksFlow, query, currentShelfId) { books, q, shelfId ->
                // 与主流阅读 App 一致：“全部”包含所有书（含已分组），
                // 子书架只显示归入该架的书；搜索始终跨全部书架匹配
                val visible = if (q.isBlank() && shelfId != null) {
                    books.filter { it.shelfId == shelfId }
                } else {
                    books
                }
                Triple(visible, q, shelfId)
            },
            importProgress,
            isGridLayout,
            libraryRepository.observeShelves(),
            selectedIds,
        ) { (books, q, shelfId), progress, grid, shelves, selected ->
            LibraryUiState(
                books = books,
                query = q,
                importProgress = progress,
                isGridLayout = grid,
                shelves = shelves,
                currentShelfId = shelfId,
                selectedIds = selected,
            )
        }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), LibraryUiState())

    private val _events = MutableSharedFlow<LibraryEvent>()
    val events: SharedFlow<LibraryEvent> = _events.asSharedFlow()

    private val _importSheet = MutableStateFlow(ImportSheetState())
    val importSheet: StateFlow<ImportSheetState> = _importSheet

    fun openImportSheet() {
        _importSheet.value = ImportSheetState(visible = true)
    }

    fun dismissImportSheet() {
        _importSheet.value = ImportSheetState()
    }

    /** 扫描设备存储中的 EPUB/PDF/TXT 文件（需已授予存储权限）。 */
    fun startScan() {
        if (_importSheet.value.scanning) return
        viewModelScope.launch {
            _importSheet.value = _importSheet.value.copy(scanning = true)
            val results = deviceBookScanner.scan()
            _importSheet.value = _importSheet.value.copy(
                scanning = false,
                scanned = true,
                results = results,
            )
        }
    }

    /** 导入扫描结果中用户勾选的文件，并关闭面板。 */
    fun importScanned(books: List<ScannedBook>) {
        dismissImportSheet()
        importBooks(books.map { Uri.fromFile(it.file) })
    }

    fun onQueryChange(newQuery: String) {
        query.value = newQuery
    }

    fun toggleLayout() {
        isGridLayout.value = !isGridLayout.value
    }

    /** 通过 SAF 导入多个书籍文件，逐本上报进度并做内容去重。 */
    fun importBooks(uris: List<Uri>) {
        if (uris.isEmpty()) return
        if (importProgress.value.running) return
        viewModelScope.launch {
            importProgress.value = ImportProgress(done = 0, total = uris.size)
            // 老版本入库的书没有哈希，先补算一次，保证与旧书也能查重
            runCatching { libraryRepository.backfillHashes() }
            var success = 0
            var fail = 0
            var duplicate = 0
            for ((i, uri) in uris.withIndex()) {
                when (val result = bookImporter.import(uri)) {
                    is ImportResult.Imported -> {
                        val id = libraryRepository.addBook(result.book)
                        if (id > 0) success++ else fail++
                    }
                    is ImportResult.Duplicate -> duplicate++
                    ImportResult.Failed -> fail++
                }
                importProgress.value = ImportProgress(done = i + 1, total = uris.size)
            }
            importProgress.value = ImportProgress()
            _events.emit(LibraryEvent.ImportFinished(success, fail, duplicate))
        }
    }

    fun deleteBook(book: Book) {
        viewModelScope.launch {
            libraryRepository.deleteBook(book)
        }
    }

    // ---------- 多选 ----------

    /** 长按进入多选，或多选模式下切换勾选。 */
    fun toggleSelection(bookId: Long) {
        selectedIds.value = selectedIds.value.let {
            if (bookId in it) it - bookId else it + bookId
        }
    }

    /** 全选当前可见书籍；若已全选则取消全选。 */
    fun selectAll() {
        val visible = uiState.value.books.map { it.id }.toSet()
        selectedIds.value = if (selectedIds.value.containsAll(visible)) emptySet() else visible
    }

    fun exitSelection() {
        selectedIds.value = emptySet()
    }

    /** 删除选中的所有书籍（含文件与封面）。 */
    fun deleteSelected() {
        val ids = selectedIds.value
        if (ids.isEmpty()) return
        val books = uiState.value.books.filter { it.id in ids }
        selectedIds.value = emptySet()
        viewModelScope.launch {
            books.forEach { libraryRepository.deleteBook(it) }
            _events.emit(LibraryEvent.BooksDeleted(books.size))
        }
    }

    /** 把选中书籍移动到子书架（null = 移出分组）。 */
    fun moveSelected(shelfId: Long?, shelfName: String?) {
        val ids = selectedIds.value.toList()
        if (ids.isEmpty()) return
        selectedIds.value = emptySet()
        viewModelScope.launch {
            libraryRepository.moveBooksToShelf(ids, shelfId)
            _events.emit(LibraryEvent.BooksMoved(ids.size, shelfName))
        }
    }

    /** 新建子书架并把选中书籍移入。 */
    fun moveSelectedToNewShelf(name: String) {
        val ids = selectedIds.value.toList()
        if (ids.isEmpty()) return
        selectedIds.value = emptySet()
        viewModelScope.launch {
            val shelfId = libraryRepository.createShelf(name.ifBlank { DEFAULT_SHELF_NAME })
            libraryRepository.moveBooksToShelf(ids, shelfId)
            _events.emit(LibraryEvent.BooksMoved(ids.size, name))
        }
    }

    // ---------- 子书架 ----------

    /** 切换当前查看的子书架（null = 全部）。 */
    fun selectShelf(shelfId: Long?) {
        currentShelfId.value = shelfId
        selectedIds.value = emptySet()
    }

    fun createShelf(name: String) {
        viewModelScope.launch {
            libraryRepository.createShelf(name.ifBlank { DEFAULT_SHELF_NAME })
        }
    }

    fun renameShelf(shelfId: Long, name: String) {
        if (name.isBlank()) return
        viewModelScope.launch { libraryRepository.renameShelf(shelfId, name) }
    }

    /** 拖拽排序后持久化子书架顺序。 */
    fun reorderShelves(orderedIds: List<Long>) {
        if (orderedIds.isEmpty()) return
        viewModelScope.launch { libraryRepository.reorderShelves(orderedIds) }
    }

    /** 删除子书架，其下书籍回到未分组。 */
    fun deleteShelf(shelfId: Long) {
        viewModelScope.launch {
            libraryRepository.deleteShelf(shelfId)
            if (currentShelfId.value == shelfId) currentShelfId.value = null
        }
    }

    private companion object {
        const val DEFAULT_SHELF_NAME = "子书架"
    }
}
