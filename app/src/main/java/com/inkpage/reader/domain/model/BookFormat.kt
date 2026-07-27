package com.inkpage.reader.domain.model

/** 支持的电子书格式。 */
enum class BookFormat(val extension: String, val mediaType: String) {
    EPUB("epub", "application/epub+zip"),
    PDF("pdf", "application/pdf"),
    TXT("txt", "text/plain"),
    CBZ("cbz", "application/vnd.comicbook+zip"),
    UNKNOWN("", "application/octet-stream");

    val isReflowable: Boolean
        get() = this == EPUB || this == TXT

    companion object {
        fun fromExtension(ext: String): BookFormat {
            val normalized = ext.lowercase().removePrefix(".")
            return entries.firstOrNull { it.extension == normalized } ?: UNKNOWN
        }

        fun fromFileName(name: String): BookFormat {
            val ext = name.substringAfterLast('.', "")
            return fromExtension(ext)
        }
    }
}
