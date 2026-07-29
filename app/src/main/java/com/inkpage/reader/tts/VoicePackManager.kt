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

/** 已导入语音包的模型家族。sherpa-onnx 对三者用不同的 config 槽位。 */
enum class VoicePackType { VITS, MATCHA, KOKORO }

/** 单个语音包的状态：就绪 / Matcha 已装但缺声码器。 */
sealed interface VoicePackStatus {
    data object NeedVocoder : VoicePackStatus
    data class Ready(val type: VoicePackType) : VoicePackStatus
}

/** 已安装语音包的列表项（[name] 即安装目录名，作为唯一标识）。 */
data class InstalledPack(val name: String, val status: VoicePackStatus)

/**
 * 识别到的语音包信息。[model] 为 VITS/Kokoro 的模型文件
 *（int8 量化版命名为 model.int8.onnx，不固定）；
 * [acousticModel] / [vocoder] 仅 Matcha 用到（声学模型与声码器是两个独立 onnx）。
 */
data class VoicePackInfo(
    val type: VoicePackType,
    val dir: File,
    val model: File? = null,
    val acousticModel: File? = null,
    val vocoder: File? = null,
)

/**
 * 可导入的神经语音包管理（sherpa-onnx 离线 TTS），支持多包共存与切换。
 *
 * 支持三类官方发布的 .tar.bz2 语音包，导入后按内容自动识别家族：
 * - VITS（如 vits-melo-tts-zh_en）：中英混读，`model*.onnx` + `lexicon.txt`
 * - Matcha（如 matcha-icefall-zh-baker）：中文韵律更自然，声学模型 + 声码器两个 onnx
 * - Kokoro（如 kokoro-multi-lang-v1_1）：多音色，`model*.onnx` + `voices.bin`
 *
 * 每个包解压到 filesDir/voicepacks/<包名> 各占一个子目录，互不影响；
 * 当前选用的包名记录在 voicepacks/.selected（jieba 词典等必须是真实文件，不能走 assets）。
 * 旧版本安装的 voicepacks/melo 目录天然就是合法的包目录，无需迁移。
 */
@Singleton
class VoicePackManager @Inject constructor(
    @ApplicationContext private val context: Context,
    @IoDispatcher private val io: CoroutineDispatcher,
) {

    /** 所有语音包的根目录，每个包一个子目录。 */
    private val packsRoot: File
        get() = File(context.filesDir, "voicepacks")

    /** 记录当前选用包名的标记文件。 */
    private val selectedFile: File
        get() = File(packsRoot, ".selected")

    /** 失败原因会透出到 Snackbar，按应用界面语言取文案。 */
    private fun msg(resId: Int, vararg args: Any): String =
        AppLanguage.wrap(context).getString(resId, *args)

    /** 各语音包安装目录（隐藏目录为临时/标记文件，跳过）。 */
    private fun packDirs(): List<File> =
        packsRoot.listFiles { f -> f.isDirectory && !f.name.startsWith(".") }
            ?.toList().orEmpty()

    /** 已安装语音包列表（无法识别的残留目录不展示）。 */
    fun listPacks(): List<InstalledPack> = packDirs().mapNotNull { dir ->
        val status = detectIn(dir)?.let { VoicePackStatus.Ready(it.type) }
            ?: if (hasMatchaAcoustic(dir)) VoicePackStatus.NeedVocoder else return@mapNotNull null
        InstalledPack(dir.name, status)
    }.sortedBy { it.name }

    /** 当前选用的包名；未显式选择或所选已删除时退到任一就绪的包。 */
    fun selectedName(): String? {
        val saved = selectedFile.takeIf { it.isFile }?.readText()?.trim()
        if (!saved.isNullOrEmpty() && File(packsRoot, saved).isDirectory) return saved
        return listPacks().firstOrNull { it.status is VoicePackStatus.Ready }?.name
    }

    /** 切换选用的语音包。 */
    suspend fun select(name: String): Unit = withContext(io) {
        packsRoot.mkdirs()
        selectedFile.writeText(name)
        Timber.i("语音包切换为: %s", name)
    }

    /** 当前选用语音包的识别结果；未安装或所选包不完整（缺声码器）返回 null。 */
    fun detect(): VoicePackInfo? =
        selectedName()?.let { detectIn(File(packsRoot, it)) }

    /**
     * 按目录内容识别语音包家族。三家共有 tokens.txt，先据此判定为语音包目录，
     * 再按特征文件区分：voices.bin→Kokoro，声学+声码器双 onnx→Matcha，其余→VITS。
     */
    fun detectIn(dir: File): VoicePackInfo? {
        if (!File(dir, "tokens.txt").isFile) return null
        val onnx = dir.listFiles { f -> f.isFile && f.extension.equals("onnx", true) }
            ?.toList().orEmpty()
        // Kokoro：带 voices.bin 的多音色模型（int8 量化版为 model.int8.onnx）
        if (File(dir, "voices.bin").isFile) {
            val model = onnx.firstOrNull { it.name.startsWith("model") } ?: onnx.firstOrNull()
            if (model != null) return VoicePackInfo(VoicePackType.KOKORO, dir, model = model)
        }
        // Matcha：声学模型 + 声码器 两个独立 onnx（须先于 VITS 判定：
        // 其声学模型名如 model-steps-3.onnx，也满足 VITS 的 model*.onnx 特征）
        val vocoder = onnx.firstOrNull {
            it.name.contains("vocos", true) ||
                it.name.contains("hifigan", true) ||
                it.name.contains("vocoder", true)
        }
        val acoustic = onnx.firstOrNull {
            it != vocoder && (it.name.contains("matcha", true) || it.name.contains("steps", true))
        }
        if (vocoder != null && acoustic != null) {
            return VoicePackInfo(VoicePackType.MATCHA, dir, acousticModel = acoustic, vocoder = vocoder)
        }
        if (acoustic != null) return null // Matcha 缺声码器，交由 NeedVocoder 状态处理
        // VITS：melo 等单模型 + 词典
        val model = onnx.firstOrNull { it.name.startsWith("model") }
        if (model != null && File(dir, "lexicon.txt").isFile) {
            return VoicePackInfo(VoicePackType.VITS, dir, model = model)
        }
        return null
    }

    /** 目录内是否已有 Matcha 声学模型（无论声码器到位与否）。 */
    private fun hasMatchaAcoustic(dir: File): Boolean =
        File(dir, "tokens.txt").isFile &&
            dir.listFiles { f ->
                f.isFile && f.extension.equals("onnx", true) &&
                    (f.name.contains("matcha", true) || f.name.contains("steps", true))
            }?.isNotEmpty() == true

    /**
     * 导入用户所选文件：.tar.bz2 按语音包解压安装；
     * 裸 .onnx 视为 Matcha 声码器（官方单独发布，如 vocos-22khz-univ.onnx）。
     * 成功返回本次导入所涉及包的状态。
     */
    suspend fun importVoicePack(uri: Uri): Result<VoicePackStatus> = withContext(io) {
        runCatching {
            if (isBzip2(uri)) importArchive(uri) else importVocoder(uri)
        }
    }

    /** 解压到临时目录校验内容后装入独立子目录，不影响其它已装语音包。 */
    private fun importArchive(uri: Uri): VoicePackStatus {
        val tmp = File(packsRoot, ".import_tmp")
        tmp.deleteRecursively()
        tmp.mkdirs()
        try {
            extractTarBz2(uri, tmp)
            // 三家语音包顶层通常带一层目录，以 tokens.txt 所在目录为包根
            val packRoot = tmp.walkTopDown()
                .firstOrNull { it.isFile && it.name == "tokens.txt" }
                ?.parentFile
                ?: error(msg(R.string.voice_pack_no_model))
            // Matcha 包可能不含声码器，允许先装声学模型后补导
            val status = detectIn(packRoot)?.let { VoicePackStatus.Ready(it.type) }
                ?: if (hasMatchaAcoustic(packRoot)) VoicePackStatus.NeedVocoder
                else error(msg(R.string.voice_pack_unsupported))
            // 包根目录名即包名；tokens.txt 直接位于压缩包顶层时兜底命名
            val name = packRoot.name.takeUnless { packRoot == tmp } ?: "voicepack"
            val target = File(packsRoot, name)
            target.deleteRecursively()
            if (!packRoot.renameTo(target)) {
                packRoot.copyRecursively(target, overwrite = true)
            }
            // 新导入的包自动设为当前选用
            selectedFile.writeText(name)
            Timber.i("语音包导入成功: %s", target)
            return status
        } finally {
            tmp.deleteRecursively()
        }
    }

    /** 把裸 .onnx 作为 Matcha 声码器装进缺声码器的包（优先当前选用的）；其余情况拒绝。 */
    private fun importVocoder(uri: Uri): VoicePackStatus {
        val dir = selectedName()?.let { File(packsRoot, it) }?.takeIf { hasMatchaAcoustic(it) }
            ?: packDirs().firstOrNull { hasMatchaAcoustic(it) && detectIn(it) == null }
            ?: error(msg(R.string.voice_pack_unsupported))
        val tmp = File(dir, ".vocoder_tmp")
        val input = context.contentResolver.openInputStream(uri)
            ?: error(msg(R.string.voice_pack_cant_read))
        input.use { ins -> tmp.outputStream().use { ins.copyTo(it) } }
        val target = File(dir, "vocoder.onnx")
        target.delete()
        if (!tmp.renameTo(target)) {
            tmp.delete()
            error(msg(R.string.voice_pack_cant_read))
        }
        Timber.i("Matcha 声码器导入成功: %s", dir.name)
        return VoicePackStatus.Ready(VoicePackType.MATCHA)
    }

    /** 读文件头判断是否 bzip2 压缩包（魔数 "BZh"）。 */
    private fun isBzip2(uri: Uri): Boolean {
        val head = ByteArray(3)
        val n = context.contentResolver.openInputStream(uri)?.use { it.read(head) } ?: -1
        return n == 3 && head[0] == 'B'.code.toByte() &&
            head[1] == 'Z'.code.toByte() && head[2] == 'h'.code.toByte()
    }

    /** 删除指定语音包；若删的是当前选用的，则清除选择（自动退到其它就绪包）。 */
    suspend fun deletePack(name: String): Unit = withContext(io) {
        File(packsRoot, name).deleteRecursively()
        if (selectedFile.takeIf { it.isFile }?.readText()?.trim() == name) {
            selectedFile.delete()
        }
        Timber.i("语音包已删除: %s", name)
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

