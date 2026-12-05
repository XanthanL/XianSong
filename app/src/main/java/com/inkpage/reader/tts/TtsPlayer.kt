package com.inkpage.reader.tts

import android.content.Context
import android.media.AudioAttributes
import android.media.AudioFocusRequest
import android.media.AudioManager
import android.speech.tts.TextToSpeech
import android.speech.tts.UtteranceProgressListener
import com.inkpage.reader.di.ApplicationScope
import com.inkpage.reader.di.IoDispatcher
import com.inkpage.reader.di.MainDispatcher
import com.inkpage.reader.domain.model.TtsPreferences
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Deferred
import kotlinx.coroutines.Job
import kotlinx.coroutines.async
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import timber.log.Timber
import java.util.Locale
import javax.inject.Inject
import javax.inject.Singleton

/** 神经语音合成缓冲深度（含正在播放的当前句，即额外预取 2 句） */
private const val SYNTH_BUFFER = 3

/** TTS 播放状态。 */
data class TtsState(
    /** 是否已装载朗读内容（播放条是否显示） */
    val active: Boolean = false,
    val playing: Boolean = false,
    /** 当前朗读的句子文本 */
    val currentSentence: String = "",
    val currentIndex: Int = 0,
    val totalSentences: Int = 0,
    /** 正在朗读的书籍标题（通知栏展示） */
    val bookTitle: String = "",
    /** TTS 引擎不可用（缺少语音数据等） */
    val engineError: Boolean = false,
)

/**
 * 双引擎离线朗读播放器：优先 [NeuralTts]（sherpa-onnx VITS 神经语音），
 * 引擎不可用时回退系统 [TextToSpeech]。
 *
 * 单例共享：ReaderViewModel 装载句子并控制播放；
 * [TtsService] 观察状态维持前台通知与后台播放。
 */
@Singleton
class TtsPlayer @Inject constructor(
    @ApplicationContext private val context: Context,
    @ApplicationScope private val scope: CoroutineScope,
    @MainDispatcher private val mainDispatcher: CoroutineDispatcher,
    @IoDispatcher private val ioDispatcher: CoroutineDispatcher,
    private val neuralTts: NeuralTts,
) {

    private val _state = MutableStateFlow(TtsState())
    val state: StateFlow<TtsState> = _state.asStateFlow()

    private var tts: TextToSpeech? = null
    private var engineReady = false
    /** 引擎初始化期间只保留一个待执行动作，避免重复创建 TextToSpeech 实例。 */
    private var initializing = false
    private var pendingAction: (() -> Unit)? = null

    private var sentences: List<String> = emptyList()
    private var index = 0
    private var prefs = TtsPreferences()

    /** 神经语音连续朗读协程；暂停/跳句/停止时取消 */
    private var speakJob: Job? = null

    /** 本次会话内神经引擎失败过则不再重试，直接走系统 TTS */
    private var neuralFailed = false

    /**
     *  utterance 世代号：暂停/跳句/停止时递增。
     * 系统 TTS 的 stop() 会给旧 utterance 回调 onError/onDone，
     * 不带世代号过滤就会把主动打断误判成引擎异常或多推进一句。
     */
    private var utteranceGeneration = 0

    private val audioManager: AudioManager? =
        context.getSystemService(Context.AUDIO_SERVICE) as? AudioManager
    private var audioFocusRequest: AudioFocusRequest? = null
    private val audioFocusListener = AudioManager.OnAudioFocusChangeListener { change ->
        when (change) {
            AudioManager.AUDIOFOCUS_LOSS, AudioManager.AUDIOFOCUS_LOSS_TRANSIENT -> {
                // 被其他音频抢占：暂停但不自动恢复，避免和用户意图抢控制权
                if (_state.value.playing) playPause()
                if (change == AudioManager.AUDIOFOCUS_LOSS) abandonAudioFocus()
            }
            else -> Unit
        }
    }

    /** 装载朗读内容并从 [startIndex] 开始播放。 */
    fun start(bookTitle: String, sentenceList: List<String>, startIndex: Int, ttsPrefs: TtsPreferences) {
        if (sentenceList.isEmpty()) return
        sentences = sentenceList
        index = startIndex.coerceIn(0, sentenceList.lastIndex)
        prefs = ttsPrefs
        neuralFailed = false
        utteranceGeneration++
        requestAudioFocus()
        _state.value = TtsState(
            active = true,
            playing = true,
            engineError = false,
            bookTitle = bookTitle,
            currentIndex = index,
            totalSentences = sentences.size,
            currentSentence = sentences[index],
        )
        speakCurrent()
    }

    fun playPause() {
        val s = _state.value
        if (!s.active) return
        if (s.playing) {
            utteranceGeneration++
            speakJob?.cancel()
            speakJob = null
            tts?.stop()
            _state.value = s.copy(playing = false)
        } else {
            _state.value = s.copy(playing = true)
            speakCurrent()
        }
    }

    fun next() = jumpTo(index + 1)

    fun previous() = jumpTo(index - 1)

    /** 跳到指定句（朗读模式下点按正文定位）。 */
    fun seekTo(sentenceIndex: Int) = jumpTo(sentenceIndex)

    fun updatePreferences(ttsPrefs: TtsPreferences) {
        // 手动切换引擎开关时重置失败标记，允许重试神经引擎
        if (ttsPrefs.neuralVoice != prefs.neuralVoice) {
            neuralFailed = false
            _state.value = _state.value.copy(engineError = false)
        }
        prefs = ttsPrefs
        applyPrefs()
        // 播放中时以新语速/音色重读当前句
        if (_state.value.playing) speakCurrent()
    }

    /** 停止朗读并释放引擎、隐藏播放条。 */
    fun stop() {
        utteranceGeneration++
        pendingAction = null
        speakJob?.cancel()
        speakJob = null
        tts?.stop()
        tts?.shutdown()
        tts = null
        engineReady = false
        neuralFailed = false
        abandonAudioFocus()
        sentences = emptyList()
        index = 0
        _state.value = TtsState()
        // 释放可能正在合成的神经引擎（内部与合成互斥，放 IO 线程避免卡主线程）
        scope.launch(ioDispatcher) { neuralTts.release() }
    }

    private fun jumpTo(newIndex: Int) {
        if (!_state.value.active) return
        if (newIndex !in sentences.indices) return
        index = newIndex
        _state.value = _state.value.copy(
            currentIndex = index,
            currentSentence = sentences[index],
        )
        if (_state.value.playing) speakCurrent()
    }

    /**
     * 从当前句开始朗读：神经引擎走协程连续循环，
     * 系统引擎走 UtteranceProgressListener 回调推进。
     */
    private fun speakCurrent() {
        utteranceGeneration++
        speakJob?.cancel()
        speakJob = null
        tts?.stop()
        if (sentences.isEmpty()) return
        if (prefs.neuralVoice && !neuralFailed) {
            speakJob = scope.launch(mainDispatcher) { neuralLoop() }
        } else {
            ensureEngine { speakSystemCurrent() }
        }
    }

    /**
     * 神经语音连续朗读：播放当前句的同时后台预合成后续句，
     * 消除句间等待；失败则回退系统引擎。
     *
     * 缓冲含当前句共 [SYNTH_BUFFER] 句：重模型（如 Kokoro）遇短句时
     * 单句合成可能慢于播放时长，双句预取让偶发慢句不至于立刻断档
     *（引擎内部串行，多挂起的 async 只是排队，不会并行争抢 CPU）。
     */
    private suspend fun CoroutineScope.neuralLoop() {
        var nextToSynth = index
        val buffer = ArrayDeque<Deferred<NeuralAudio?>>()
        fun fill() {
            while (buffer.size < SYNTH_BUFFER && nextToSynth <= sentences.lastIndex) {
                val text = sentences[nextToSynth]
                buffer += async(ioDispatcher) { neuralTts.synthesize(text, prefs.speed, prefs.neuralSpeakerId) }
                nextToSynth++
            }
        }
        try {
            fill()
            while (isActive && _state.value.playing) {
                val audio = buffer.removeFirst().await()
                if (!isActive) return
                if (audio == null) {
                    Timber.w("神经语音引擎不可用，回退系统语音")
                    neuralFailed = true
                    ensureEngine { speakSystemCurrent() }
                    return
                }
                // 播当前句前先补满后续句的合成队列
                fill()
                val ok = neuralTts.play(audio)
                if (!isActive) return
                if (!ok) {
                    Timber.w("神经语音播放失败，回退系统语音")
                    neuralFailed = true
                    ensureEngine { speakSystemCurrent() }
                    return
                }
                if (!_state.value.playing) return
                // 末句播完也要推进索引，播放条进度才能走到 100%；
                // currentSentence 保留末句文本，高亮随索引越界自然消失。
                index = (index + 1).coerceAtMost(sentences.size)
                _state.value = _state.value.copy(
                    currentIndex = index,
                    currentSentence = sentences.getOrNull(index) ?: sentences.last(),
                    playing = buffer.isNotEmpty(),
                )
                if (buffer.isEmpty()) return
            }
        } finally {
            // 取消残留合成任务，否则子协程会拖住本 Job 并白耗算力
            buffer.forEach { it.cancel() }
        }
    }

    /**
     * 确保系统 TTS 实例存在。初始化回调较晚返回，期间可能连续触发
     * 跳句/暂停；这里只保留最后一个待执行动作，避免重复 new TextToSpeech。
     */
    private fun ensureEngine(onReady: () -> Unit) {
        if (engineReady && tts != null) {
            onReady()
            return
        }
        pendingAction = onReady
        startEngineInitIfNeeded()
    }

    /** 真正创建 TextToSpeech；不碰 pendingAction，便于新会话接手过期回调。 */
    private fun startEngineInitIfNeeded() {
        if (initializing || engineReady) return
        // 从过期回调接手时，旧实例仍在；先关掉再建新的，避免 TextToSpeech 泄漏
        tts?.let { runCatching { it.shutdown() } }
        tts = null
        initializing = true
        val requestedGeneration = utteranceGeneration
        tts = TextToSpeech(context) { status ->
            scope.launch(mainDispatcher) {
                initializing = false
                // 初始化期间用户已停止/切换引擎：丢弃这次回调
                // 不能清 pendingAction：停止后可能已经开始新一轮朗读。
                // 若新会话正在等引擎，这里接手重新初始化。
                if (requestedGeneration != utteranceGeneration || !_state.value.active) {
                    if (_state.value.active && pendingAction != null) startEngineInitIfNeeded()
                    return@launch
                }
                if (status == TextToSpeech.SUCCESS) {
                    engineReady = true
                    applyPrefs()
                    installProgressListener()
                    _state.value = _state.value.copy(engineError = false)
                    pendingAction?.let { action ->
                        pendingAction = null
                        action()
                    }
                } else {
                    Timber.e("TTS 引擎初始化失败: $status")
                    pendingAction = null
                    _state.value = _state.value.copy(engineError = true, playing = false)
                }
            }
        }
    }

    private fun applyPrefs() {
        val engine = tts ?: return
        engine.setSpeechRate(prefs.speed.coerceIn(0.25f, 3f))
        engine.setPitch(prefs.pitch.coerceIn(0.5f, 2f))
        if (prefs.languageTag.isNotBlank()) {
            runCatching { engine.language = Locale.forLanguageTag(prefs.languageTag) }
        }
        if (prefs.voiceId.isNotBlank()) {
            runCatching {
                engine.voices?.firstOrNull { it.name == prefs.voiceId }?.let { engine.voice = it }
            }
        }
    }

    private fun installProgressListener() {
        tts?.setOnUtteranceProgressListener(object : UtteranceProgressListener() {
            override fun onStart(utteranceId: String?) = Unit

            override fun onDone(utteranceId: String?) {
                scope.launch(mainDispatcher) {
                    if (!isCurrentUtterance(utteranceId) || !_state.value.playing) return@launch
                    if (index < sentences.lastIndex) {
                        index++
                        _state.value = _state.value.copy(
                            currentIndex = index,
                            currentSentence = sentences[index],
                        )
                        speakSystemCurrent()
                    } else {
                        // 全书读完
                        _state.value = _state.value.copy(playing = false)
                    }
                }
            }

            @Deprecated("Deprecated in Java")
            override fun onError(utteranceId: String?) {
                scope.launch(mainDispatcher) {
                    if (!isCurrentUtterance(utteranceId) || !_state.value.playing) return@launch
                    _state.value = _state.value.copy(playing = false, engineError = true)
                }
            }
        })
    }

    /** 旧 utterance 的回调不参与当前播放状态推进。 */
    private fun isCurrentUtterance(utteranceId: String?): Boolean =
        utteranceId?.startsWith("inkpage_${utteranceGeneration}_") == true

    /** 用系统 TextToSpeech 朗读当前句。 */
    private fun speakSystemCurrent() {
        if (!_state.value.playing) return
        val engine = tts ?: return
        val sentence = sentences.getOrNull(index) ?: return
        val utteranceId = "inkpage_${utteranceGeneration}_$index"
        val result = engine.speak(sentence, TextToSpeech.QUEUE_FLUSH, null, utteranceId)
        if (result != TextToSpeech.SUCCESS) {
            Timber.e("TTS speak 失败: $result")
            _state.value = _state.value.copy(playing = false, engineError = true)
        }
    }

    // ---------- 音频焦点 ----------

    /** 抢焦点失败只是日志告警：仍允许朗读，由用户/system 音量与通知栏控制兜底。 */
    private fun requestAudioFocus() {
        val manager = audioManager ?: return
        val request = AudioFocusRequest.Builder(AudioManager.AUDIOFOCUS_GAIN)
            .setAudioAttributes(
                AudioAttributes.Builder()
                    .setUsage(AudioAttributes.USAGE_MEDIA)
                    .setContentType(AudioAttributes.CONTENT_TYPE_SPEECH)
                    .build()
            )
            .setOnAudioFocusChangeListener(audioFocusListener)
            .build()
        audioFocusRequest = request
        val result = manager.requestAudioFocus(request)
        if (result != AudioManager.AUDIOFOCUS_REQUEST_GRANTED) {
            Timber.w("TTS 音频焦点申请失败: $result")
        }
    }

    private fun abandonAudioFocus() {
        val manager = audioManager ?: return
        val request = audioFocusRequest ?: return
        audioFocusRequest = null
        runCatching { manager.abandonAudioFocusRequest(request) }
    }
}
