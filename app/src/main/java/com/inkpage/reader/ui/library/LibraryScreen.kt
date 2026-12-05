package com.inkpage.reader.ui.library

import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.systemBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.DriveFileMove
import androidx.compose.material.icons.automirrored.filled.ViewList
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.GridView
import androidx.compose.material.icons.filled.SelectAll
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ExtendedFloatingActionButton
import androidx.compose.material3.FloatingActionButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.inkpage.reader.R
import com.inkpage.reader.domain.model.Book
import com.inkpage.reader.domain.model.LibraryBackgroundMode
import com.inkpage.reader.domain.model.Shelf
import com.inkpage.reader.ui.common.swipeToNavigate

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun LibraryScreen(
    onOpenBook: (Long) -> Unit,
    onOpenSettings: () -> Unit,
    viewModel: LibraryViewModel = hiltViewModel(),
) {
    val uiState by viewModel.uiState.collectAsStateWithLifecycle()
    val prefs by viewModel.readerPreferences.collectAsStateWithLifecycle()
    val importSheet by viewModel.importSheet.collectAsStateWithLifecycle()
    val snackbarHostState = remember { SnackbarHostState() }

    var showCreateShelf by remember { mutableStateOf(false) }
    var shelfToManage by remember { mutableStateOf<Shelf?>(null) }
    var showMoveDialog by remember { mutableStateOf(false) }
    var showDeleteSelected by remember { mutableStateOf(false) }

    val importLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenMultipleDocuments(),
    ) { uris ->
        // 持久化读权限并导入
        viewModel.importBooks(uris)
    }

    // 多选模式下按返回键退出多选
    BackHandler(enabled = uiState.selectionMode) { viewModel.exitSelection() }

    val importSuccessTemplate = stringResource(R.string.library_import_success)
    val importFailedText = stringResource(R.string.library_import_failed)
    val duplicateTemplate = stringResource(R.string.import_duplicate_skipped)
    val failCountTemplate = stringResource(R.string.library_import_fail_count)
    val booksDeletedTemplate = stringResource(R.string.library_books_deleted)
    val booksMovedTemplate = stringResource(R.string.library_books_moved)
    val booksMovedToTemplate = stringResource(R.string.library_books_moved_to)
    androidx.compose.runtime.LaunchedEffect(Unit) {
        viewModel.events.collect { event ->
            when (event) {
                is LibraryEvent.ImportFinished -> {
                    val parts = buildList {
                        if (event.successCount > 0) add(String.format(importSuccessTemplate, event.successCount))
                        if (event.duplicateCount > 0) add(String.format(duplicateTemplate, event.duplicateCount))
                        if (event.failCount > 0) add(String.format(failCountTemplate, event.failCount))
                    }
                    snackbarHostState.showSnackbar(
                        if (parts.isEmpty()) importFailedText else parts.joinToString(" · "),
                    )
                }
                is LibraryEvent.BooksDeleted ->
                    snackbarHostState.showSnackbar(String.format(booksDeletedTemplate, event.count))
                is LibraryEvent.BooksMoved -> {
                    val msg = if (event.shelfName == null) {
                        String.format(booksMovedTemplate, event.count)
                    } else {
                        String.format(booksMovedToTemplate, event.count, event.shelfName)
                    }
                    snackbarHostState.showSnackbar(msg)
                }
            }
        }
    }

    // 搜索栏隐藏时清空搜索词，避免残留过滤导致书架不全
    androidx.compose.runtime.LaunchedEffect(prefs.showLibrarySearchBar) {
        if (!prefs.showLibrarySearchBar) viewModel.onQueryChange("")
    }

    val chipColors = shelfChipColors(prefs)
    // “继续阅读”只在“全部”且未搜索、未多选时出现，避免与分架/搜索结果重复
    val continueBook = remember(
        uiState.books, uiState.query, uiState.currentShelfId, uiState.selectionMode,
    ) {
        if (uiState.query.isBlank() && uiState.currentShelfId == null && !uiState.selectionMode) {
            uiState.books
                .filter { it.lastOpenedAt > 0L && it.progress in 0.01f..0.99f }
                .maxByOrNull { it.lastOpenedAt }
        } else {
            null
        }
    }

    Box(
        modifier = Modifier
            .fillMaxSize()
            // 大幅向左滑动进入设置页（与前进转场“新页从右滑入”方向连贯）
            .swipeToNavigate(onSwipeLeft = onOpenSettings),
    ) {
        // 背景层：自定义图 / 纯色 / 跟随主题
        LibraryBackgroundLayer(prefs = prefs)

        Scaffold(
            modifier = Modifier.systemBarsPadding(),
            // 背景由 LibraryBackgroundLayer 提供，Scaffold 保持透明
            containerColor = Color.Transparent,
            topBar = {
                if (uiState.selectionMode) {
                    SelectionTopBar(
                        selectedCount = uiState.selectedIds.size,
                        onExit = viewModel::exitSelection,
                        onSelectAll = viewModel::selectAll,
                        onMove = { showMoveDialog = true },
                        onDelete = { showDeleteSelected = true },
                    )
                } else {
                    TopAppBar(
                        title = {
                            // 书香气质的标题：衬线字 + 拉开字距，并向右留出呼吸感
                            Text(
                                stringResource(R.string.library_title),
                                modifier = Modifier.padding(start = 8.dp),
                                style = MaterialTheme.typography.headlineSmall.copy(
                                    fontFamily = FontFamily.Serif,
                                    fontWeight = FontWeight.SemiBold,
                                    letterSpacing = 2.sp,
                                ),
                            )
                        },
                        colors = TopAppBarDefaults.topAppBarColors(
                            containerColor = Color.Transparent,
                        ),
                        actions = {
                            IconButton(onClick = viewModel::toggleLayout) {
                                Icon(
                                    imageVector = if (uiState.isGridLayout) {
                                        Icons.AutoMirrored.Filled.ViewList
                                    } else {
                                        Icons.Filled.GridView
                                    },
                                    contentDescription = stringResource(R.string.library_toggle_layout),
                                )
                            }
                            IconButton(onClick = onOpenSettings) {
                                Icon(Icons.Filled.Settings, contentDescription = stringResource(R.string.settings_title))
                            }
                        },
                    )
                }
            },
            floatingActionButton = {
                if (!uiState.selectionMode) {
                    LibraryImportFab(prefs = prefs, onClick = viewModel::openImportSheet)
                }
            },
            snackbarHost = { SnackbarHost(snackbarHostState) },
        ) { padding ->
            Box(modifier = Modifier.fillMaxSize().padding(padding)) {
                val onBookClick: (Book) -> Unit = { book ->
                    if (uiState.selectionMode) viewModel.toggleSelection(book.id) else onOpenBook(book.id)
                }
                val onBookLongClick: (Book) -> Unit = { book ->
                    viewModel.toggleSelection(book.id)
                }
                val bookContent: @Composable () -> Unit = {
                    Column(modifier = Modifier.fillMaxSize()) {
                        if (continueBook != null) {
                            ContinueReadingCard(
                                book = continueBook,
                                colors = chipColors,
                                onClick = { onOpenBook(continueBook.id) },
                                modifier = Modifier.padding(horizontal = 16.dp, vertical = 8.dp),
                            )
                        }
                        // 子书架分组：全部 + 各书架 + 新建
                        ShelfChipsRow(
                            shelves = uiState.shelves,
                            currentShelfId = uiState.currentShelfId,
                            colors = chipColors,
                            onSelect = viewModel::selectShelf,
                            onCreate = { showCreateShelf = true },
                            onManage = { shelfToManage = it },
                            onReorder = viewModel::reorderShelves,
                        )
                        when {
                            uiState.books.isEmpty() -> LibraryEmptyState()
                            uiState.isGridLayout -> BookGrid(
                                books = uiState.books,
                                selectionMode = uiState.selectionMode,
                                selectedIds = uiState.selectedIds,
                                onClick = onBookClick,
                                onLongClick = onBookLongClick,
                            )
                            else -> BookList(
                                books = uiState.books,
                                selectionMode = uiState.selectionMode,
                                selectedIds = uiState.selectedIds,
                                onClick = onBookClick,
                                onLongClick = onBookLongClick,
                            )
                        }
                    }
                }

                // 搜索栏默认隐藏，由设置页“书架搜索栏”开关控制
                if (prefs.showLibrarySearchBar) {
                    LibrarySearchBar(
                        query = uiState.query,
                        onQueryChange = viewModel::onQueryChange,
                        modifier = Modifier.padding(horizontal = 16.dp, vertical = 8.dp),
                        contentBelow = bookContent,
                    )
                } else {
                    bookContent()
                }

                // 批量导入进度：n/m + 进度条
                AnimatedVisibility(
                    visible = uiState.importProgress.running,
                    modifier = Modifier.align(Alignment.Center),
                ) {
                    ImportProgressCard(progress = uiState.importProgress)
                }
            }
        }
    }

    // 导入书籍底部面板：手动选文件 / 自动扫描设备
    if (importSheet.visible) {
        ImportBookSheet(
            state = importSheet,
            onDismiss = viewModel::dismissImportSheet,
            onPickFromFiles = {
                viewModel.dismissImportSheet()
                importLauncher.launch(arrayOf("*/*"))
            },
            onStartScan = viewModel::startScan,
            onImportSelected = viewModel::importScanned,
        )
    }

    if (showCreateShelf) {
        CreateShelfDialog(
            onConfirm = {
                viewModel.createShelf(it)
                showCreateShelf = false
            },
            onDismiss = { showCreateShelf = false },
        )
    }

    shelfToManage?.let { shelf ->
        ShelfManageDialog(
            shelf = shelf,
            onRename = {
                viewModel.renameShelf(shelf.id, it)
                shelfToManage = null
            },
            onDelete = {
                viewModel.deleteShelf(shelf.id)
                shelfToManage = null
            },
            onDismiss = { shelfToManage = null },
        )
    }

    if (showMoveDialog) {
        MoveToShelfDialog(
            shelves = uiState.shelves,
            onMove = { shelfId, shelfName ->
                viewModel.moveSelected(shelfId, shelfName)
                showMoveDialog = false
            },
            onMoveToNewShelf = {
                viewModel.moveSelectedToNewShelf(it)
                showMoveDialog = false
            },
            onDismiss = { showMoveDialog = false },
        )
    }

    if (showDeleteSelected) {
        DeleteBooksDialog(
            count = uiState.selectedIds.size,
            onConfirm = {
                viewModel.deleteSelected()
                showDeleteSelected = false
            },
            onDismiss = { showDeleteSelected = false },
        )
    }
}

/** 多选模式顶栏：已选数量 + 全选 / 移动 / 删除 / 退出。 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun SelectionTopBar(
    selectedCount: Int,
    onExit: () -> Unit,
    onSelectAll: () -> Unit,
    onMove: () -> Unit,
    onDelete: () -> Unit,
) {
    TopAppBar(
        title = { Text(stringResource(R.string.library_selected_count, selectedCount)) },
        colors = TopAppBarDefaults.topAppBarColors(containerColor = Color.Transparent),
        navigationIcon = {
            IconButton(onClick = onExit) {
                Icon(Icons.Filled.Close, contentDescription = stringResource(R.string.library_exit_selection))
            }
        },
        actions = {
            IconButton(onClick = onSelectAll) {
                Icon(Icons.Filled.SelectAll, contentDescription = stringResource(R.string.library_select_all))
            }
            IconButton(onClick = onMove) {
                Icon(
                    Icons.AutoMirrored.Filled.DriveFileMove,
                    contentDescription = stringResource(R.string.library_move),
                )
            }
            IconButton(onClick = onDelete) {
                Icon(Icons.Filled.Delete, contentDescription = stringResource(R.string.library_delete))
            }
        },
    )
}

/** 导入书籍 FAB（图片背景用液态玻璃样式，纯色背景跟随背景加深/提亮）。 */
@Composable
private fun LibraryImportFab(
    prefs: com.inkpage.reader.domain.model.ReaderPreferences,
    onClick: () -> Unit,
) {
    val isImageBackdrop = prefs.libraryBackgroundMode == LibraryBackgroundMode.IMAGE
    if (isImageBackdrop) {
        // 图片类背景：半透明 + 高光描边，模拟液态玻璃浮在图上
        val fabShape = RoundedCornerShape(16.dp)
        ExtendedFloatingActionButton(
            onClick = onClick,
            modifier = Modifier.border(
                width = 1.dp,
                brush = Brush.linearGradient(
                    listOf(Color.White.copy(alpha = 0.55f), Color.White.copy(alpha = 0.12f)),
                ),
                shape = fabShape,
            ),
            shape = fabShape,
            containerColor = MaterialTheme.colorScheme.background.copy(alpha = 0.30f),
            contentColor = MaterialTheme.colorScheme.onBackground,
            elevation = FloatingActionButtonDefaults.elevation(0.dp, 0.dp, 0.dp, 0.dp),
            icon = { Icon(Icons.Filled.Add, contentDescription = null) },
            text = { Text(stringResource(R.string.library_import)) },
        )
    } else {
        // 纯色背景模式下 FAB 跟随背景色加深/提亮一档，其余模式跟随主题色盘
        val fabContainer = if (prefs.libraryBackgroundMode == LibraryBackgroundMode.COLOR) {
            val base = Color(prefs.libraryBackgroundColor)
            if (base.luminance() > 0.5f) {
                lerp(base, Color.Black, 0.12f)
            } else {
                lerp(base, Color.White, 0.18f)
            }
        } else {
            MaterialTheme.colorScheme.primaryContainer
        }
        val fabContent = if (fabContainer.luminance() > 0.5f) {
            Color(0xFF1B1B18)
        } else {
            Color(0xFFF5F3EC)
        }
        ExtendedFloatingActionButton(
            onClick = onClick,
            containerColor = fabContainer,
            contentColor = fabContent,
            icon = { Icon(Icons.Filled.Add, contentDescription = null) },
            text = { Text(stringResource(R.string.library_import)) },
        )
    }
}

/** 居中的导入进度卡片：正在导入 n/m。 */
@Composable
private fun ImportProgressCard(progress: ImportProgress) {
    Surface(
        shape = RoundedCornerShape(16.dp),
        tonalElevation = 6.dp,
        shadowElevation = 6.dp,
    ) {
        Column(
            modifier = Modifier.padding(horizontal = 24.dp, vertical = 20.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            Text(
                text = stringResource(
                    R.string.library_importing_progress,
                    progress.done,
                    progress.total,
                ),
                style = MaterialTheme.typography.bodyMedium,
            )
            LinearProgressIndicator(
                progress = {
                    if (progress.total == 0) 0f else progress.done.toFloat() / progress.total
                },
                modifier = Modifier
                    .padding(top = 12.dp)
                    .width(180.dp),
            )
        }
    }
}

@Composable
private fun BookGrid(
    books: List<Book>,
    selectionMode: Boolean,
    selectedIds: Set<Long>,
    onClick: (Book) -> Unit,
    onLongClick: (Book) -> Unit,
) {
    LazyVerticalGrid(
        columns = GridCells.Adaptive(minSize = 112.dp),
        contentPadding = PaddingValues(16.dp),
        modifier = Modifier.fillMaxSize(),
    ) {
        items(books, key = { it.id }) { book ->
            BookGridItem(
                book = book,
                selectionMode = selectionMode,
                selected = book.id in selectedIds,
                onClick = { onClick(book) },
                onLongClick = { onLongClick(book) },
            )
        }
    }
}

@Composable
private fun BookList(
    books: List<Book>,
    selectionMode: Boolean,
    selectedIds: Set<Long>,
    onClick: (Book) -> Unit,
    onLongClick: (Book) -> Unit,
) {
    LazyColumn(
        contentPadding = PaddingValues(16.dp),
        modifier = Modifier.fillMaxSize(),
    ) {
        items(books, key = { it.id }) { book ->
            BookListItem(
                book = book,
                selectionMode = selectionMode,
                selected = book.id in selectedIds,
                onClick = { onClick(book) },
                onLongClick = { onLongClick(book) },
            )
        }
    }
}

@Composable
private fun LibraryEmptyState() {
    Column(
        modifier = Modifier
            .fillMaxSize()
            .padding(32.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = androidx.compose.foundation.layout.Arrangement.Center,
    ) {
        Text(
            text = stringResource(R.string.library_empty_title),
            style = MaterialTheme.typography.titleMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        Text(
            text = stringResource(R.string.library_empty_subtitle),
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.padding(top = 8.dp),
        )
    }
}
