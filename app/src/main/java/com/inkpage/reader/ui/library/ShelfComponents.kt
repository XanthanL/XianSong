package com.inkpage.reader.ui.library

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectDragGesturesAfterLongPress
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowForward
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Folder
import androidx.compose.material.icons.filled.FolderOff
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.ListItem
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.toMutableStateList
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.zIndex
import com.inkpage.reader.R
import com.inkpage.reader.domain.model.Book
import com.inkpage.reader.domain.model.LibraryBackgroundMode
import com.inkpage.reader.domain.model.ReaderPreferences
import com.inkpage.reader.domain.model.Shelf
import com.inkpage.reader.ui.theme.LibraryGradientPresets
import kotlin.math.abs

/** 书架 chips 的自适应配色：保证在自定义图片/纯色背景上不被背景“糊”掉。 */
data class ShelfChipColors(
    val content: Color,
    val border: Color,
    val container: Color,
    val selectedContent: Color,
    val selectedContainer: Color,
)

/**
 * 按书架背景模式计算 chips 配色（与导入 FAB 同一自适应策略）：
 * - 图片背景：半透明玻璃底 + 主题前景，任意图上都可读
 * - 纯色/渐变背景：按背景亮度取深/浅反色前景
 * - 跟随主题：保持原有主题色盘
 */
@Composable
fun shelfChipColors(prefs: ReaderPreferences): ShelfChipColors {
    val scheme = MaterialTheme.colorScheme
    return when {
        prefs.libraryBackgroundMode == LibraryBackgroundMode.IMAGE &&
            prefs.backgroundImagePath.isNotBlank() -> ShelfChipColors(
            content = scheme.onBackground,
            border = scheme.onBackground.copy(alpha = 0.30f),
            container = scheme.background.copy(alpha = 0.30f),
            selectedContent = scheme.primary,
            selectedContainer = scheme.background.copy(alpha = 0.62f),
        )

        prefs.libraryBackgroundMode == LibraryBackgroundMode.COLOR -> {
            val gradient = LibraryGradientPresets[prefs.libraryBackgroundColor]
            val bright = if (gradient != null) {
                gradient.map { Color(it).luminance() }.average() > 0.5
            } else {
                Color(prefs.libraryBackgroundColor).luminance() > 0.5f
            }
            val content = if (bright) Color(0xFF1B1B18) else Color(0xFFF5F3EC)
            ShelfChipColors(
                content = content.copy(alpha = 0.85f),
                border = content.copy(alpha = 0.35f),
                container = Color.Transparent,
                selectedContent = content,
                selectedContainer = content.copy(alpha = 0.16f),
            )
        }

        else -> ShelfChipColors(
            content = scheme.onSurfaceVariant,
            border = scheme.outlineVariant,
            container = Color.Transparent,
            selectedContent = scheme.primary,
            selectedContainer = scheme.primary.copy(alpha = 0.14f),
        )
    }
}

/**
 * 「继续阅读」入口：微信读书 / Apple Books 共有的书架首屏模式。
 * 只取最近打开且未读完的一本，点按直接续读；配色复用 chips 的自适应规则。
 */
@Composable
fun ContinueReadingCard(
    book: Book,
    colors: ShelfChipColors,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    Surface(
        shape = RoundedCornerShape(16.dp),
        color = colors.container,
        contentColor = colors.content,
        border = BorderStroke(1.dp, colors.border),
        modifier = modifier
            .fillMaxWidth()
            .clickable(onClick = onClick),
    ) {
        Row(
            modifier = Modifier.padding(12.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            BookCover(book, Modifier.width(52.dp).aspectRatio(0.7f))
            Column(
                modifier = Modifier.weight(1f).padding(start = 14.dp),
                verticalArrangement = Arrangement.spacedBy(4.dp),
            ) {
                Text(
                    stringResource(R.string.library_continue_reading),
                    style = MaterialTheme.typography.labelSmall,
                    color = colors.content.copy(alpha = 0.7f),
                )
                Text(
                    book.title,
                    style = MaterialTheme.typography.titleMedium,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                if (book.author.isNotBlank()) {
                    Text(
                        book.author,
                        style = MaterialTheme.typography.bodySmall,
                        color = colors.content.copy(alpha = 0.7f),
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
                Row(verticalAlignment = Alignment.CenterVertically) {
                    LinearProgressIndicator(
                        progress = { book.progress.coerceIn(0f, 1f) },
                        modifier = Modifier
                            .weight(1f)
                            .height(2.dp),
                        trackColor = colors.border,
                    )
                    Text(
                        "${(book.progress * 100).toInt()}%",
                        style = MaterialTheme.typography.labelSmall,
                        modifier = Modifier.padding(start = 8.dp),
                    )
                }
            }
            Icon(
                Icons.AutoMirrored.Filled.ArrowForward,
                contentDescription = null,
                tint = colors.content,
                modifier = Modifier
                    .padding(start = 8.dp)
                    .size(20.dp),
            )
        }
    }
}

/**
 * 书架分组 chips 行：「全部」 + 各子书架 + 「＋」新建。
 * 子书架 chip 长按后拖动可调整顺序（松手持久化）；
 * 长按不拖动直接松手则弹出管理（改名 / 删除）对话框。
 */
@Composable
fun ShelfChipsRow(
    shelves: List<Shelf>,
    currentShelfId: Long?,
    colors: ShelfChipColors,
    onSelect: (Long?) -> Unit,
    onCreate: () -> Unit,
    onManage: (Shelf) -> Unit,
    onReorder: (List<Long>) -> Unit,
    modifier: Modifier = Modifier,
) {
    // 拖拽过程中的本地顺序副本，松手后才回调持久化
    val order = remember(shelves) { shelves.toMutableStateList() }
    var draggingId by remember { mutableStateOf<Long?>(null) }
    var dragOffset by remember { mutableFloatStateOf(0f) }
    val chipWidths = remember { mutableStateMapOf<Long, Float>() }
    val spacingPx = with(LocalDensity.current) { CHIP_SPACING.toPx() }
    val haptics = LocalHapticFeedback.current

    Row(
        modifier = modifier
            .fillMaxWidth()
            .horizontalScroll(rememberScrollState())
            .padding(horizontal = 16.dp, vertical = 4.dp),
        horizontalArrangement = Arrangement.spacedBy(CHIP_SPACING),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        ShelfChip(
            label = stringResource(R.string.shelf_all),
            selected = currentShelfId == null,
            colors = colors,
            onClick = { onSelect(null) },
        )
        order.forEach { shelf ->
            key(shelf.id) {
                val isDragging = draggingId == shelf.id
                ShelfChip(
                    label = shelf.name,
                    selected = currentShelfId == shelf.id,
                    colors = colors,
                    onClick = { onSelect(shelf.id) },
                    modifier = Modifier
                        .zIndex(if (isDragging) 1f else 0f)
                        .graphicsLayer {
                            translationX = if (isDragging) dragOffset else 0f
                        }
                        .onGloballyPositioned { chipWidths[shelf.id] = it.size.width.toFloat() }
                        .pointerInput(shelf.id) {
                            var totalDrag = 0f
                            detectDragGesturesAfterLongPress(
                                onDragStart = {
                                    totalDrag = 0f
                                    draggingId = shelf.id
                                    dragOffset = 0f
                                    haptics.performHapticFeedback(HapticFeedbackType.LongPress)
                                },
                                onDrag = { change, amount ->
                                    change.consume()
                                    totalDrag += abs(amount.x) + abs(amount.y)
                                    dragOffset += amount.x
                                    // 越过邻居一半宽度即交换位置，并折算偏移量
                                    while (true) {
                                        val idx = order.indexOfFirst { it.id == shelf.id }
                                        if (dragOffset > 0 && idx < order.lastIndex) {
                                            val nextW = chipWidths[order[idx + 1].id] ?: break
                                            if (dragOffset > nextW / 2 + spacingPx / 2) {
                                                order.add(idx + 1, order.removeAt(idx))
                                                dragOffset -= nextW + spacingPx
                                            } else break
                                        } else if (dragOffset < 0 && idx > 0) {
                                            val prevW = chipWidths[order[idx - 1].id] ?: break
                                            if (-dragOffset > prevW / 2 + spacingPx / 2) {
                                                order.add(idx - 1, order.removeAt(idx))
                                                dragOffset += prevW + spacingPx
                                            } else break
                                        } else break
                                    }
                                },
                                onDragEnd = {
                                    // 几乎没移动 = 长按管理；拖动过 = 持久化新顺序
                                    if (totalDrag <= viewConfiguration.touchSlop) {
                                        onManage(shelf)
                                    } else {
                                        onReorder(order.map { it.id })
                                    }
                                    draggingId = null
                                    dragOffset = 0f
                                },
                                onDragCancel = {
                                    draggingId = null
                                    dragOffset = 0f
                                },
                            )
                        },
                )
            }
        }
        // 新建子书架
        Icon(
            imageVector = Icons.Filled.Add,
            contentDescription = stringResource(R.string.shelf_new),
            tint = colors.content,
            modifier = Modifier
                .clip(RoundedCornerShape(50))
                .clickable(onClick = onCreate)
                .padding(6.dp)
                .size(20.dp),
        )
    }
}

private val CHIP_SPACING = 8.dp

/** 单个书架 chip（配色由 [ShelfChipColors] 随背景自适应）。 */
@Composable
private fun ShelfChip(
    label: String,
    selected: Boolean,
    colors: ShelfChipColors,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val shape = RoundedCornerShape(50)
    Text(
        text = label,
        style = MaterialTheme.typography.labelLarge,
        color = if (selected) colors.selectedContent else colors.content,
        modifier = modifier
            .clip(shape)
            .background(if (selected) colors.selectedContainer else colors.container, shape)
            .border(
                width = 1.dp,
                color = if (selected) Color.Transparent else colors.border,
                shape = shape,
            )
            .clickable(onClick = onClick)
            .padding(horizontal = 14.dp, vertical = 7.dp),
    )
}

/** 新建子书架对话框（名称预填默认名）。 */
@Composable
fun CreateShelfDialog(
    onConfirm: (String) -> Unit,
    onDismiss: () -> Unit,
) {
    val defaultName = stringResource(R.string.shelf_default_name)
    var name by remember { mutableStateOf(defaultName) }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(stringResource(R.string.shelf_new)) },
        text = {
            OutlinedTextField(
                value = name,
                onValueChange = { name = it },
                label = { Text(stringResource(R.string.shelf_name_label)) },
                singleLine = true,
            )
        },
        confirmButton = {
            TextButton(onClick = { onConfirm(name.ifBlank { defaultName }) }) {
                Text(stringResource(R.string.shelf_save))
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text(stringResource(R.string.common_cancel)) }
        },
    )
}

/** 管理子书架对话框：改名 / 删除（删除不影响其中书籍）。 */
@Composable
fun ShelfManageDialog(
    shelf: Shelf,
    onRename: (String) -> Unit,
    onDelete: () -> Unit,
    onDismiss: () -> Unit,
) {
    var name by remember(shelf.id) { mutableStateOf(shelf.name) }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(shelf.name) },
        text = {
            Column {
                OutlinedTextField(
                    value = name,
                    onValueChange = { name = it },
                    label = { Text(stringResource(R.string.shelf_name_label)) },
                    singleLine = true,
                )
                Text(
                    text = stringResource(R.string.shelf_delete_hint),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(top = 12.dp),
                )
            }
        },
        confirmButton = {
            TextButton(
                onClick = { if (name.isNotBlank()) onRename(name) },
            ) { Text(stringResource(R.string.shelf_save)) }
        },
        dismissButton = {
            Row {
                TextButton(onClick = onDelete) {
                    Text(
                        stringResource(R.string.common_delete),
                        color = MaterialTheme.colorScheme.error,
                    )
                }
                TextButton(onClick = onDismiss) { Text(stringResource(R.string.common_cancel)) }
            }
        },
    )
}

/** 「移动到」对话框：未分组 / 各子书架 / 新建书架并移入。 */
@Composable
fun MoveToShelfDialog(
    shelves: List<Shelf>,
    onMove: (shelfId: Long?, shelfName: String?) -> Unit,
    onMoveToNewShelf: (String) -> Unit,
    onDismiss: () -> Unit,
) {
    var creating by remember { mutableStateOf(false) }
    if (creating) {
        CreateShelfDialog(
            onConfirm = { onMoveToNewShelf(it) },
            onDismiss = { creating = false },
        )
        return
    }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(stringResource(R.string.move_to_shelf)) },
        text = {
            Column {
                ListItem(
                    headlineContent = { Text(stringResource(R.string.move_out_of_shelf)) },
                    leadingContent = { Icon(Icons.Filled.FolderOff, contentDescription = null) },
                    modifier = Modifier.clickable(onClick = { onMove(null, null) }),
                )
                shelves.forEach { shelf ->
                    ListItem(
                        headlineContent = { Text(shelf.name) },
                        leadingContent = { Icon(Icons.Filled.Folder, contentDescription = null) },
                        modifier = Modifier.clickable(onClick = { onMove(shelf.id, shelf.name) }),
                    )
                }
                HorizontalDivider()
                ListItem(
                    headlineContent = { Text(stringResource(R.string.shelf_new)) },
                    leadingContent = { Icon(Icons.Filled.Add, contentDescription = null) },
                    modifier = Modifier.clickable(onClick = { creating = true }),
                )
            }
        },
        confirmButton = {},
        dismissButton = {
            TextButton(onClick = onDismiss) { Text(stringResource(R.string.common_cancel)) }
        },
    )
}

/** 多选删除确认对话框。 */
@Composable
fun DeleteBooksDialog(
    count: Int,
    onConfirm: () -> Unit,
    onDismiss: () -> Unit,
) {
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(stringResource(R.string.library_delete)) },
        text = { Text(stringResource(R.string.library_delete_selected_confirm, count)) },
        confirmButton = {
            TextButton(onClick = onConfirm) {
                Text(
                    stringResource(R.string.library_delete),
                    color = MaterialTheme.colorScheme.error,
                )
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text(stringResource(R.string.common_cancel)) }
        },
    )
}
