package com.inkpage.reader.ui.navigation

/** 应用导航路由定义。 */
object Destinations {
    const val LIBRARY = "library"
    const val SETTINGS = "settings"

    const val READER_ROUTE = "reader/{bookId}"
    const val READER_ARG_BOOK_ID = "bookId"

    fun reader(bookId: Long): String = "reader/$bookId"
}
