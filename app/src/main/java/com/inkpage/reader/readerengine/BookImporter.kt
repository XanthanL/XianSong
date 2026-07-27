package com.inkpage.reader.readerengine

import android.content.Context
import android.graphics.Bitmap
import android.net.Uri
import android.provider.OpenableColumns
import com.inkpage.reader.di.IoDispatcher
import com.inkpage.reader.domain.model.Book
import com.inkpage.reader.domain.model.BookFormat
import com.inkpage.reader.domain.repository.LibraryRepository
import com.inkpage.reader.util.FileHashes
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.withContext
import org.readium.r2.shared.publication.Publication
import org.readium.r2.shared.publication.services.cover
import timber.log.Timber
import java.io.File
import javax.inject.Inject
import javax.inject.Singleton

/** 单个文件的导入结果。 */
sealed interface ImportResult {
    data class Imported(val book: Book) : ImportResult

    /** 与已入库书籍内容相同，跳过导入 */
    data class Duplicate(val existing: Book) : ImportResult

    data object Failed : ImportResult
}

/**
 * 通过 SAF 选中的 [Uri] 导入书籍：
 * 1. 计算源文件哈希去重，重复则跳过；
 * 2. 复制文件到应用内部存储（files/books），避免依赖外部读权限；
 * 3. 用 Readium 打开以提取书名、作者、封面；
 * 4. 返回可入库的 [Book]。
 */
@Singleton
class BookImporter @Inject constructor(
    @ApplicationContext private val context: Context,
    private val openerService: PublicationOpenerService,
    private val txtToEpubConverter: TxtToEpubConverter,
    private val libraryRepository: LibraryRepository,
    @IoDispatcher private val ioDispatcher: CoroutineDispatcher,
) {

    private val booksDir: File get() = File(context.filesDir, "books").apply { mkdirs() }
    private val coversDir: File get() = File(context.filesDir, "covers").apply { mkdirs() }

    suspend fun import(uri: Uri): ImportResult = withContext(ioDispatcher) {
        val displayName = queryDisplayName(uri) ?: "未命名书籍.epub"
        val format = BookFormat.fromFileName(displayName)
        if (format == BookFormat.UNKNOWN) {
            Timber.w("不支持的文件格式: $displayName")
            return@withContext ImportResult.Failed
        }

        // 先算源文件哈希查重，避免重复入库（TXT 也用源文件哈希，不受转换影响）
        val hash = runCatching {
            context.contentResolver.openInputStream(uri)?.use { FileHashes.sha256(it) }
        }.getOrNull()
        if (hash != null) {
            libraryRepository.findByHash(hash)?.let { return@withContext ImportResult.Duplicate(it) }
        }

        val safeBase = "${System.currentTimeMillis()}_${sanitize(displayName)}"
        val dest = File(booksDir, safeBase)
        val copied = runCatching {
            context.contentResolver.openInputStream(uri)?.use { input ->
                dest.outputStream().use { output -> input.copyTo(output) }
            } ?: return@runCatching false
            true
        }.getOrElse {
            Timber.e(it, "复制书籍文件失败")
            false
        }
        if (!copied || !dest.exists() || dest.length() == 0L) {
            dest.delete()
            return@withContext ImportResult.Failed
        }

        // Readium 不直接支持 TXT：转为最小 EPUB 后再入库
        var bookFile = dest
        if (format == BookFormat.TXT) {
            val epubFile = File(booksDir, "$safeBase.epub")
            val ok = txtToEpubConverter.convert(dest, epubFile, displayName.substringBeforeLast('.'))
            dest.delete()
            if (!ok) return@withContext ImportResult.Failed
            bookFile = epubFile
        }

        val publication = openerService.open(bookFile)
        if (publication == null) {
            // 无法解析（可能损坏或不支持），回滚
            bookFile.delete()
            return@withContext ImportResult.Failed
        }

        val title = publication.metadata.title?.takeIf { it.isNotBlank() }
            ?: displayName.substringBeforeLast('.')
        val author = publication.metadata.authors.firstOrNull()?.name.orEmpty()
        val coverPath = saveCover(publication, safeBase)
        publication.close()

        ImportResult.Imported(
            Book(
                title = title,
                author = author,
                filePath = bookFile.absolutePath,
                coverPath = coverPath,
                format = format,
                fileHash = hash,
            )
        )
    }

    private suspend fun saveCover(publication: Publication, baseName: String): String? {
        val bitmap: Bitmap = runCatching { publication.cover() }.getOrNull() ?: return null
        val coverFile = File(coversDir, "$baseName.png")
        return runCatching {
            coverFile.outputStream().use { out ->
                bitmap.compress(Bitmap.CompressFormat.PNG, 90, out)
            }
            coverFile.absolutePath
        }.getOrElse {
            Timber.w(it, "保存封面失败")
            null
        }
    }

    private fun queryDisplayName(uri: Uri): String? {
        return runCatching {
            context.contentResolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)
                ?.use { cursor ->
                    if (cursor.moveToFirst()) {
                        val idx = cursor.getColumnIndex(OpenableColumns.DISPLAY_NAME)
                        if (idx >= 0) cursor.getString(idx) else null
                    } else null
                }
        }.getOrNull() ?: uri.lastPathSegment?.substringAfterLast('/')
    }

    private fun sanitize(name: String): String =
        name.replace(Regex("[^\\w.\\-\\u4e00-\\u9fa5]"), "_").take(80)
}
