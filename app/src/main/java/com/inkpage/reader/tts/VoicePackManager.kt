package com.inkpage.reader.tts

import android.content.Context
import android.net.Uri
import com.inkpage.reader.R
import com.inkpage.reader.di.IoDispatcher
import com.inkpage.reader.util.AppLanguage
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.withContext
import org.apache.commons.compress.archivers.tar.TarArchiveInputStream
import org.apache.commons.compress.compressors.bzip2.BZip2CompressorInputStream
import timber.log.Timber
import java.io.BufferedInputStream
import java.io.File
import javax.inject.Inject
import javax.inject.Singleton

/**
 * 可导入的 VITS 语音包管理（如 vits-melo-tts-zh_en，神经语音唯一来源）。
 *
 * 语音包为 sherpa-onnx 官方发布的 .tar.bz2，导入后解压到
 * filesDir/voicepacks/melo（jieba 词典等必须是真实文件，不能走 assets）。
 */
@Singleton
class VoicePackManager @Inject constructor(
    @ApplicationContext private val context: Context,
    @IoDispatcher private val io: CoroutineDispatcher,
) {

    /** 已导入语音包的安装目录。 */
    val meloDir: File
        get() = File(context.filesDir, "voicepacks/melo")

    /** 失败原因会透出到 Snackbar，按应用界面语言取文案。 */
    private fun msg(resId: Int, vararg args: Any): String =
        AppLanguage.wrap(context).getString(resId, *args)

    /** 语音包是否已导入且文件齐全。 */
    fun isMeloInstalled(): Boolean =
        File(meloDir, "model.onnx").isFile &&
            File(meloDir, "lexicon.txt").isFile &&
            File(meloDir, "tokens.txt").isFile

    /**
     * 从用户所选的 .tar.bz2 导入语音包。
     * 解压到临时目录校验内容后原子替换，失败不影响已装语音包。
     */
    suspend fun importMelo(uri: Uri): Result<Unit> = withContext(io) {
        runCatching {
            val tmp = File(context.filesDir, "voicepacks/.import_tmp")
            tmp.deleteRecursively()
            tmp.mkdirs()
            try {
                extractTarBz2(uri, tmp)
                // 语音包顶层通常带一层目录，以 model.onnx 所在目录为包根
                val packRoot = tmp.walkTopDown()
                    .firstOrNull { it.isFile && it.name == "model.onnx" }
                    ?.parentFile
                    ?: error(msg(R.string.voice_pack_no_model))
                require(File(packRoot, "lexicon.txt").isFile && File(packRoot, "tokens.txt").isFile) {
                    msg(R.string.voice_pack_missing_files)
                }
                meloDir.deleteRecursively()
                meloDir.parentFile?.mkdirs()
                if (!packRoot.renameTo(meloDir)) {
                    packRoot.copyRecursively(meloDir, overwrite = true)
                }
                Timber.i("语音包导入成功: %s", meloDir)
            } finally {
                tmp.deleteRecursively()
            }
        }
    }

    /** 删除已导入的语音包（回退到系统语音）。 */
    suspend fun deleteMelo(): Unit = withContext(io) {
        meloDir.deleteRecursively()
        Timber.i("语音包已删除")
    }

    private fun extractTarBz2(uri: Uri, target: File) {
        val input = context.contentResolver.openInputStream(uri)
            ?: error(msg(R.string.voice_pack_cant_read))
        input.use { raw ->
            TarArchiveInputStream(BZip2CompressorInputStream(BufferedInputStream(raw))).use { tar ->
                var entry = tar.nextEntry
                while (entry != null) {
                    val out = File(target, entry.name)
                    // 防路径穿越
                    if (!out.canonicalPath.startsWith(target.canonicalPath + File.separator)) {
                        error(msg(R.string.voice_pack_bad_path, entry.name))
                    }
                    if (entry.isDirectory) {
                        out.mkdirs()
                    } else {
                        out.parentFile?.mkdirs()
                        out.outputStream().use { tar.copyTo(it) }
                    }
                    entry = tar.nextEntry
                }
            }
        }
    }
}
