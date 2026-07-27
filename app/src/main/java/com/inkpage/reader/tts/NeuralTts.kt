package com.inkpage.reader.tts

import android.media.AudioAttributes
import android.media.AudioFormat
import android.media.AudioTrack
import android.os.Process
import android.os.SystemClock
import com.inkpage.reader.di.IoDispatcher
import com.k2fsa.sherpa.onnx.OfflineTts
import com.k2fsa.sherpa.onnx.OfflineTtsConfig
import com.k2fsa.sherpa.onnx.OfflineTtsModelConfig
import com.k2fsa.sherpa.onnx.OfflineTtsVitsModelConfig
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.delay
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withContext
import timber.log.Timber
import java.io.File
import javax.inject.Inject
import javax.inject.Singleton

/** AudioTrack 单次写入的采样数（约 0.2 秒 @22050Hz，写间隙检查协程取消） */
private const val WRITE_CHUNK = 4096

/** 一句话的合成结果（float PCM）。 */
class NeuralAudio(val samples: FloatArray, val sampleRate: Int)

/**
 * 基于 sherpa-onnx VITS 的神经网络离线语音引擎。
 *
 * 仅在已导入 melo 语音包（中英混读）时可用；
 * 未导入或引擎初始化失败时由 [TtsPlayer] 回退系统 TTS。
 *
 * 引擎懒加载（首次合成约 1~3 秒），[release] 后自动重新加载。
 */
@Singleton
class NeuralTts @Inject constructor(
    @IoDispatcher private val io: CoroutineDispatcher,
    private val voicePackManager: VoicePackManager,
) {

    private var engine: OfflineTts? = null
    private var initFailed = false

    /** 引擎生命周期锁：generate 与 release 互斥，防止合成中释放 native 指针 */
    private val engineLock = Any()

    /**
     * 合成一句话，返回 PCM；引擎不可用或合成失败返回 null。
     * 纯符号等无声内容返回空采样（播放时直接跳过）。
     */
    suspend fun synthesize(text: String, speed: Float): NeuralAudio? = withContext(io) {
        synchronized(engineLock) {
            // 降到后台优先级再建引擎/推理：ONNX 工作线程继承创建线程的优先级，
            // 预取期间推理几乎全程运行，不降级会饱和 CPU 饿死主线程
            //（WebView 滚动需要每个 touchmove 同步往返主线程，首当其冲被卡死）
            val tid = Process.myTid()
            val oldPriority = Process.getThreadPriority(tid)
            try {
                Process.setThreadPriority(Process.THREAD_PRIORITY_BACKGROUND)
                val tts = obtainEngineLocked() ?: return@withContext null
                runCatching { tts.generate(text, 0, speed.coerceIn(0.25f, 3f)) }
                    .onFailure { Timber.e(it, "神经语音合成失败") }
                    .getOrNull()
            } finally {
                Process.setThreadPriority(tid, oldPriority)
            }
        }?.let { NeuralAudio(it.samples, it.sampleRate) }
    }

    /** 播放合成结果，播完（含尾音）返回 true；协程取消时立即停止发声。 */
    suspend fun play(audio: NeuralAudio): Boolean {
        if (audio.samples.isEmpty()) return true
        return play(audio.samples, audio.sampleRate)
    }

    /** 释放引擎（停止朗读后省内存；语音包变化后也需调用以重建）。 */
    fun release() {
        synchronized(engineLock) {
            runCatching { engine?.release() }
            engine = null
            initFailed = false
        }
    }

    private fun obtainEngineLocked(): OfflineTts? {
        engine?.let { return it }
        if (initFailed) return null
        // 未导入语音包时直接交给系统 TTS，不标记失败（导入后无需重启即可用）
        if (!voicePackManager.isMeloInstalled()) return null
        return runCatching { createEngine() }
            .onFailure {
                Timber.e(it, "神经语音引擎初始化失败")
                initFailed = true
            }
            .getOrNull()
            ?.also { engine = it }
    }

    private fun createEngine(): OfflineTts {
        val dir = voicePackManager.meloDir
        val dict = File(dir, "dict")
        // 数字/日期等文本规整规则，包内有哪个用哪个。
        // 注意：new_heteronym.fst 不在官方 melo 示例的规则链里，误挂会干扰注音导致吐字异常
        val fsts = listOf("date.fst", "number.fst", "phone.fst")
            .map { File(dir, it) }
            .filter { it.isFile }
            .joinToString(",") { it.absolutePath }
        Timber.i("神经语音：加载已导入的 melo 语音包")
        return OfflineTts(
            null,
            OfflineTtsConfig(
                model = OfflineTtsModelConfig(
                    vits = OfflineTtsVitsModelConfig(
                        model = File(dir, "model.onnx").absolutePath,
                        lexicon = File(dir, "lexicon.txt").absolutePath,
                        tokens = File(dir, "tokens.txt").absolutePath,
                        dictDir = if (dict.isDirectory) dict.absolutePath else "",
                    ),
                    // 2 线程够用：预取管线已能掩盖合成耗时，
                    // 线程给多会饱和 CPU 导致阅读界面滚动/选择卡死
                    numThreads = 2,
                ),
                ruleFsts = fsts,
            ),
        )
    }

    /** 用 AudioTrack 流式播放 float PCM，播完（含尾音）才返回。 */
    private suspend fun play(samples: FloatArray, sampleRate: Int): Boolean = withContext(io) {
        val minBuf = AudioTrack.getMinBufferSize(
            sampleRate, AudioFormat.CHANNEL_OUT_MONO, AudioFormat.ENCODING_PCM_FLOAT,
        )
        val track = AudioTrack.Builder()
            .setAudioAttributes(
                AudioAttributes.Builder()
                    .setUsage(AudioAttributes.USAGE_MEDIA)
                    .setContentType(AudioAttributes.CONTENT_TYPE_SPEECH)
                    .build()
            )
            .setAudioFormat(
                AudioFormat.Builder()
                    .setEncoding(AudioFormat.ENCODING_PCM_FLOAT)
                    .setSampleRate(sampleRate)
                    .setChannelMask(AudioFormat.CHANNEL_OUT_MONO)
                    .build()
            )
            .setTransferMode(AudioTrack.MODE_STREAM)
            .setBufferSizeInBytes(maxOf(minBuf, WRITE_CHUNK * Float.SIZE_BYTES))
            .build()
        try {
            track.play()
            var offset = 0
            while (offset < samples.size) {
                ensureActive()
                val written = track.write(
                    samples, offset, minOf(WRITE_CHUNK, samples.size - offset),
                    AudioTrack.WRITE_BLOCKING,
                )
                if (written < 0) {
                    Timber.e("AudioTrack 写入失败: $written")
                    return@withContext false
                }
                offset += written
            }
            // 等尾音播完再返回，保证句间衔接自然；加超时兜底防止个别设备计数异常
            val deadline = SystemClock.elapsedRealtime() +
                samples.size * 1000L / sampleRate + 2000
            while (track.playbackHeadPosition < samples.size &&
                SystemClock.elapsedRealtime() < deadline
            ) {
                ensureActive()
                delay(30)
            }
            true
        } finally {
            runCatching {
                track.pause()
                track.flush()
                track.release()
            }
        }
    }
}
