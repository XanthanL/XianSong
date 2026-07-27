package com.inkpage.reader.data.preferences

import android.content.Context
import android.net.Uri
import com.inkpage.reader.di.IoDispatcher
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.withContext
import timber.log.Timber
import java.io.File
import javax.inject.Inject
import javax.inject.Singleton

/**
 * 背景图存储：把用户选择的图片复制到应用私有目录持久保存，
 * 避免因相册原图被移动/删除导致背景失效。
 * 书架与阅读共用同一张背景图，只保留最新一张。
 */
@Singleton
class BackgroundImageStore @Inject constructor(
    @ApplicationContext private val context: Context,
    @IoDispatcher private val ioDispatcher: CoroutineDispatcher,
) {
    private companion object {
        const val PREFIX = "app_bg"
    }

    private val dir: File
        get() = File(context.filesDir, "backgrounds").apply { mkdirs() }

    /** 导入图片，成功返回本地文件绝对路径；旧图会被清理，只保留最新一张。 */
    suspend fun import(uri: Uri): String? = withContext(ioDispatcher) {
        runCatching {
            val dest = File(dir, "${PREFIX}_${System.currentTimeMillis()}.img")
            val copied = context.contentResolver.openInputStream(uri)?.use { input ->
                dest.outputStream().use { output -> input.copyTo(output) }
                true
            } ?: false
            if (!copied) return@runCatching null
            dir.listFiles()
                ?.filter { it.name != dest.name }
                ?.forEach { it.delete() }
            dest.absolutePath
        }.getOrElse { e ->
            Timber.e(e, "导入背景图失败")
            null
        }
    }

    /** 删除已保存的背景图。 */
    suspend fun clear() {
        withContext(ioDispatcher) {
            runCatching {
                dir.listFiles()?.forEach { it.delete() }
            }
        }
    }
}
