package com.inkpage.reader.data.mapper

import com.inkpage.reader.data.local.entity.BookEntity
import com.inkpage.reader.data.local.entity.BookmarkEntity
import com.inkpage.reader.data.local.entity.ShelfEntity
import com.inkpage.reader.domain.model.Book
import com.inkpage.reader.domain.model.BookFormat
import com.inkpage.reader.domain.model.Bookmark
import com.inkpage.reader.domain.model.Shelf

fun BookEntity.toDomain(): Book = Book(
    id = id,
    title = title,
    author = author,
    filePath = filePath,
    coverPath = coverPath,
    format = runCatching { BookFormat.valueOf(format) }.getOrDefault(BookFormat.UNKNOWN),
    progress = progress,
    locatorJson = locatorJson,
    addedAt = addedAt,
    lastOpenedAt = lastOpenedAt,
    shelfId = shelfId,
    fileHash = fileHash,
)

fun Book.toEntity(): BookEntity = BookEntity(
    id = id,
    title = title,
    author = author,
    filePath = filePath,
    coverPath = coverPath,
    format = format.name,
    progress = progress,
    locatorJson = locatorJson,
    addedAt = addedAt,
    lastOpenedAt = lastOpenedAt,
    shelfId = shelfId,
    fileHash = fileHash,
)

fun ShelfEntity.toDomain(): Shelf = Shelf(id = id, name = name, createdAt = createdAt, sortOrder = sortOrder)

fun Shelf.toEntity(): ShelfEntity = ShelfEntity(id = id, name = name, createdAt = createdAt, sortOrder = sortOrder)

fun BookmarkEntity.toDomain(): Bookmark = Bookmark(
    id = id,
    bookId = bookId,
    locatorJson = locatorJson,
    label = label,
    progress = progress,
    createdAt = createdAt,
)

fun Bookmark.toEntity(): BookmarkEntity = BookmarkEntity(
    id = id,
    bookId = bookId,
    locatorJson = locatorJson,
    label = label,
    progress = progress,
    createdAt = createdAt,
)
