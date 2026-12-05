package com.inkpage.reader.tts

import android.media.AudioAttributes
import android.media.AudioFormat
import android.media.AudioTrack
import android.os.Process
import android.os.SystemClock
import com.inkpage.reader.di.IoDispatcher
import com.k2fsa.sherpa.onnx.OfflineTts
import com.k2fsa.sherpa.onnx.OfflineTtsConfig
import com.k2fsa.sherpa.onnx.OfflineTtsKokoroModelConfig
import com.k2fsa.sherpa.onnx.OfflineTtsMatchaModelConfig
import com.k2fsa.sherpa.onnx.OfflineTtsModelConfig
import com.k2fsa.sherpa.onnx.OfflineTtsVitsModelConfig
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.delay
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.isActive
import kotlinx.coroutines.withContext
import timber.log.Timber
import java.io.File
import javax.inject.Inject
import javax.inject.Singleton
import kotlin.math.abs

/** AudioTrack 单次写入的采样数（约 0.2 秒 @22050Hz，写间隙检查协程取消） */
private const val WRITE_CHUNK = 4096

/** 句尾静音：默认 0.2s 连续朗读像每句都顿一下，压到 0.08s 保留断句感但不拖沓 */
private const val SILENCE_SCALE = 0.08f

/** VITS 官方默认扰动值。之前压到 0.6/0.75 后语调发平，反而更像机器念稿 */
private const val VITS_NOISE_SCALE = 0.667f
private const val VITS_NOISE_SCALE_W = 0.8f

/** 只做去直流、边缘去爆音与上限保护；不逐句拉齐峰值，否则相邻句音量会跳 */
private const val PEAK_CEILING = 0.98f
private const val DC_DECAY = 0.995f
private const val EDGE_FADE_SAMPLES = 160

/**
 * 推理线程数。2 线程够用：预取管线已能掩盖合成耗时，
 * 线程给多会饱和 CPU 导致阅读界面滚动/选择卡死。
 */
private const val NUM_THREADS = 2

/** 一句话的合成结果（float PCM）。 */
class NeuralAudio(val samples: FloatArray, val sampleRate: Int)

/**
 * 基于 sherpa-onnx 的神经网络离线语音引擎，支持 VITS / Matcha / Kokoro 三类语音包。
 *
 * 仅在已导入语音包时可用；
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
     * AudioTrack 跨句复用：每句新建/释放轨道会引入可闻的断档，
     * 且采样率相同的句子完全可以直接续写。
     */
    private val trackLock = Any()
    private var audioTrack: AudioTrack? = null
    private var trackSampleRate = 0
    private var trackGeneration = 0

    /**
     * 合成一句话，返回 PCM；引擎不可用或合成失败返回 null。
     * 纯符号等无声内容返回空采样（播放时直接跳过）。
     * [speakerId] 为多音色包（Kokoro）的音色编号，超出范围时收拢到合法区间。
     */
    suspend fun synthesize(text: String, speed: Float, speakerId: Int = 0): NeuralAudio? = withContext(io) {
        // 预取队列被取消时，排在后面的任务还没拿到引擎锁就能退出，
        // 避免跳句/停止后继续白跑合成。
        val activeBeforeLock = currentCoroutineContext().isActive
        if (!activeBeforeLock) return@withContext null
        synchronized(engineLock) {
            if (!activeBeforeLock) return@withContext null
            // 降到后台优先级再建引擎/推理：ONNX 工作线程继承创建线程的优先级，
            // 预取期间推理几乎全程运行，不降级会饱和 CPU 饿死主线程
            //（WebView 滚动需要每个 touchmove 同步往返主线程，首当其冲被卡死）
            val tid = Process.myTid()
            val oldPriority = Process.getThreadPriority(tid)
            try {
                Process.setThreadPriority(Process.THREAD_PRIORITY_BACKGROUND)
                val tts = obtainEngineLocked() ?: return@withContext null
                val sid = speakerId.coerceIn(0, (tts.numSpeakers() - 1).coerceAtLeast(0))
                runCatching { tts.generate(text, sid, speed.coerceIn(0.25f, 3f)) }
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
        synchronized(trackLock) {
            runCatching { audioTrack?.release() }
            audioTrack = null
            trackSampleRate = 0
            trackGeneration++
        }
    }

    private fun obtainEngineLocked(): OfflineTts? {
        engine?.let { return it }
        if (initFailed) return null
        // 未导入语音包时直接交给系统 TTS，不标记失败（导入后无需重启即可用）
        val pack = voicePackManager.detect() ?: return null
        return runCatching { createEngine(pack) }
            .onFailure {
                Timber.e(it, "神经语音引擎初始化失败")
                initFailed = true
            }
            .getOrNull()
            ?.also { engine = it }
    }

    private fun createEngine(pack: VoicePackInfo): OfflineTts {
        val dir = pack.dir
        val dict = File(dir, "dict")
        val dictDir = if (dict.isDirectory) dict.absolutePath else ""
        // 数字/日期等文本规整规则，包内有哪个用哪个（kokoro 中文包为 *-zh.fst 命名）。
        // 注意：new_heteronym.fst 不在官方 melo 示例的规则链里，误挂会干扰注音导致吐字异常
        val fsts = listOf("date.fst", "number.fst", "phone.fst", "date-zh.fst", "number-zh.fst", "phone-zh.fst")
            .map { File(dir, it) }
            .filter { it.isFile }
            .joinToString(",") { it.absolutePath }
        Timber.i("神经语音：加载语音包，家族=%s", pack.type)
        val modelConfig = when (pack.type) {
            VoicePackType.VITS -> OfflineTtsModelConfig(
                vits = OfflineTtsVitsModelConfig(
                    model = requireNotNull(pack.model).absolutePath,
                    lexicon = File(dir, "lexicon.txt").absolutePath,
                    tokens = File(dir, "tokens.txt").absolutePath,
                    dictDir = dictDir,
                    noiseScale = VITS_NOISE_SCALE,
                    noiseScaleW = VITS_NOISE_SCALE_W,
                ),
                numThreads = NUM_THREADS,
            )
            VoicePackType.MATCHA -> OfflineTtsModelConfig(
                matcha = OfflineTtsMatchaModelConfig(
                    acousticModel = requireNotNull(pack.acousticModel).absolutePath,
                    vocoder = requireNotNull(pack.vocoder).absolutePath,
                    lexicon = File(dir, "lexicon.txt").absolutePath,
                    tokens = File(dir, "tokens.txt").absolutePath,
                    dictDir = dictDir,
                ),
                numThreads = NUM_THREADS,
            )
            VoicePackType.KOKORO -> OfflineTtsModelConfig(
                kokoro = OfflineTtsKokoroModelConfig(
                    // int8 量化包的模型名为 model.int8.onnx，以识别结果为准
                    model = requireNotNull(pack.model).absolutePath,
                    voices = File(dir, "voices.bin").absolutePath,
                    tokens = File(dir, "tokens.txt").absolutePath,
                    // 多语言包带多个 lexicon（如 lexicon-zh.txt / lexicon-us-en.txt），逗号拼接
                    lexicon = dir.listFiles { f ->
                        f.isFile && f.name.startsWith("lexicon") && f.extension.equals("txt", true)
                    }?.sortedBy { it.name }?.joinToString(",") { it.absolutePath }.orEmpty(),
                    // 英文发音依赖 espeak-ng 数据目录
                    dataDir = File(dir, "espeak-ng-data")
                        .let { if (it.isDirectory) it.absolutePath else "" },
                    dictDir = dictDir,
                ),
                numThreads = NUM_THREADS,
            )
        }
        return OfflineTts(
            null,
            OfflineTtsConfig(
                model = modelConfig,
                ruleFsts = fsts,
                maxNumSentences = 1,
                silenceScale = SILENCE_SCALE,
            ),
        )
    }

    /** 用复用的 AudioTrack 流式播放 float PCM，播完（含尾音）才返回。 */
    private suspend fun play(samples: FloatArray, sampleRate: Int): Boolean = withContext(io) {
        val pcm = preparePcm(samples)
        val (track, generation) = obtainTrack(sampleRate)
        val startPosition = track.playbackHeadPosition
        try {
            track.play()
            var offset = 0
            while (offset < pcm.size) {
                ensureActive()
                val written = track.write(
                    pcm, offset, minOf(WRITE_CHUNK, pcm.size - offset),
                    AudioTrack.WRITE_BLOCKING,
                )
                if (written < 0) {
                    Timber.e("AudioTrack 写入失败: $written")
                    synchronized(trackLock) { if (generation == trackGeneration) track.flush() }
                    return@withContext false
                }
                offset += written
            }
            // 等尾音播完再返回；playbackHeadPosition 是累计值，需相对本句起点比较
            val deadline = SystemClock.elapsedRealtime() +
                pcm.size * 1000L / sampleRate + 2000
            while (track.playbackHeadPosition < startPosition + pcm.size &&
                SystemClock.elapsedRealtime() < deadline
            ) {
                ensureActive()
                delay(30)
            }
            true
        } catch (e: CancellationException) {
            // 主动停止/跳句：清掉已排队音频，否则下一句会先吐出上一句的尾巴
            synchronized(trackLock) {
                if (generation == trackGeneration) {
                    track.pause()
                    track.flush()
                }
            }
            throw e
        }
    }

    private fun obtainTrack(sampleRate: Int): Pair<AudioTrack, Int> = synchronized(trackLock) {
        val current = audioTrack
        if (current != null && trackSampleRate == sampleRate) {
            current to trackGeneration
        } else {
            current?.let { runCatching { it.release() } }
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
            audioTrack = track
            trackSampleRate = sampleRate
            trackGeneration++
            track to trackGeneration
        }
    }

    /**
     * 去直流 + 边缘淡入淡出 + 峰值上限。
     * 关键是不做逐句峰值归一：每句拉到 0.85 会让轻声词被放大、重读被压平，
     * 句与句之间音量忽高忽低，听感上就是“鬼畜”。模型自身的动态保留下来。
     */
    private fun preparePcm(samples: FloatArray): FloatArray {
        if (samples.isEmpty()) return samples
        val out = samples.copyOf()
        var prevInput = 0f
        var prevOutput = 0f
        var peak = 0f
        for (i in out.indices) {
            val input = out[i]
            val filtered = input - prevInput + DC_DECAY * prevOutput
            prevInput = input
            prevOutput = filtered
            out[i] = filtered
            val magnitude = abs(filtered)
            if (magnitude > peak) peak = magnitude
        }
        if (peak > PEAK_CEILING) {
            val scale = PEAK_CEILING / peak
            for (i in out.indices) out[i] *= scale
        }
        // 3~4ms 淡入淡出消掉模型首尾的爆音，短到听不出句间空隙
        val fade = minOf(EDGE_FADE_SAMPLES, out.size / 8)
        if (fade > 1) {
            for (i in 0 until fade) {
                val gain = i.toFloat() / fade
                out[i] *= gain
                out[out.size - 1 - i] *= gain
            }
        }
        return out
    }
}
