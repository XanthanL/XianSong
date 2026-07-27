package com.inkpage.reader.readerengine

import android.os.Environment
import com.inkpage.reader.di.IoDispatcher
import com.inkpage.reader.domain.model.BookFormat
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.withContext
import timber.log.Timber
import java.io.File
import javax.inject.Inject
import javax.inject.Singleton

/** 扫描到的候选书籍文件。 */
data class ScannedBook(
    val file: File,
    /** 文件名（含扩展名） */
    val name: String,
    val sizeBytes: Long,
    /** 相对内部存储根目录的所在文件夹，如 Download/books */
    val folder: String,
)

/**
 * 扫描手机内部存储中的电子书文件（EPUB / PDF），
 * 供“导入书籍”面板一键勾选导入，免去用户在文件管理器里翻找。
 * TXT 不参与扫描（手机里的 .txt 几乎全是日志/配置），仍可手动选文件导入。
 *
 * 需要“所有文件访问”权限（Android 11+）或存储读权限（Android 10 及以下），
 * 无权限时扫描结果为空，由 UI 层先引导授权。
 */
@Singleton
class DeviceBookScanner @Inject constructor(
    @IoDispatcher private val io: CoroutineDispatcher,
) {

    private companion object {
        /** 目录递归深度上限，防止异常目录树拖慢扫描 */
        const val MAX_DEPTH = 10

        /** 结果条数上限 */
        const val MAX_RESULTS = 300
    }

    suspend fun scan(): List<ScannedBook> = withContext(io) {
        val root = Environment.getExternalStorageDirectory() ?: return@withContext emptyList()
        val rootPath = root.absolutePath
        runCatching {
            root.walkTopDown()
                .maxDepth(MAX_DEPTH)
                .onEnter { dir -> shouldEnter(root, dir) }
                .filter { it.isFile && isBookCandidate(it) }
                .take(MAX_RESULTS)
                .toList()
        }.getOrElse { e ->
            Timber.e(e, "扫描书籍文件失败")
            emptyList()
        }
            .sortedByDescending { it.lastModified() }
            .map { f ->
                ScannedBook(
                    file = f,
                    name = f.name,
                    sizeBytes = f.length(),
                    folder = f.parent.orEmpty()
                        .removePrefix(rootPath)
                        .trim('/', '\\')
                        .ifEmpty { "/" },
                )
            }
    }

    /** 跳过隐藏目录与 Android 系统目录（应用沙箱本就读不到，还很深） */
    private fun shouldEnter(root: File, dir: File): Boolean {
        if (dir == root) return true
        if (dir.name.startsWith(".")) return false
        if (dir.parentFile == root && dir.name.equals("Android", ignoreCase = true)) return false
        return true
    }

    private fun isBookCandidate(file: File): Boolean {
        val format = BookFormat.fromFileName(file.name)
        return when (format) {
            BookFormat.EPUB, BookFormat.PDF -> file.length() > 0
            else -> false
        }
    }
}
