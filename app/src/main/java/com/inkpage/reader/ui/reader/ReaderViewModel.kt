package com.inkpage.reader.ui.reader

import android.content.Context
import android.net.Uri
import androidx.annotation.StringRes
import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.inkpage.reader.R
import com.inkpage.reader.data.preferences.BackgroundImageStore
import com.inkpage.reader.domain.model.Book
import com.inkpage.reader.domain.model.BookFormat
import com.inkpage.reader.domain.model.Bookmark
import com.inkpage.reader.domain.model.LibraryBackgroundMode
import com.inkpage.reader.domain.model.ReaderPreferences
import com.inkpage.reader.domain.model.TocEntry
import com.inkpage.reader.domain.model.TtsPreferences
import com.inkpage.reader.domain.repository.LibraryRepository
import com.inkpage.reader.domain.repository.PreferencesRepository
import com.inkpage.reader.readerengine.PublicationOpenerService
import com.inkpage.reader.tts.TtsPlayer
import com.inkpage.reader.tts.TtsService
import com.inkpage.reader.tts.TtsState
import com.inkpage.reader.ui.navigation.Destinations
import com.inkpage.reader.util.AppLanguage
import dagger.hilt.android.lifecycle.HiltViewModel
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.firstOrNull
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import org.json.JSONObject
import org.readium.r2.shared.ExperimentalReadiumApi
import org.readium.r2.shared.publication.Link
import org.readium.r2.shared.publication.Locator
import org.readium.r2.shared.publication.Publication
import org.readium.r2.shared.publication.services.content.Content
import org.readium.r2.shared.publication.services.content.content
import org.readium.r2.shared.publication.services.positions
import org.readium.r2.shared.util.mediatype.MediaType
import org.readium.r2.shared.util.use
import timber.log.Timber
import java.io.File
import javax.inject.Inject
import kotlin.math.abs

sealed interface ReaderUiState {
    data object Loading : ReaderUiState
    data object Error : ReaderUiState
    data class Content(
        val book: Book,
        val publication: Publication,
        val initialLocator: Locator?,
        val toc: List<TocEntry>,
    ) : ReaderUiState
}

/** 需要下发给导航器（Fragment）执行的一次性命令。 */
sealed interface ReaderCommand {
    data class GoTo(val locator: Locator) : ReaderCommand
}

/** 阅读器一次性事件（Snackbar 提示等）。 */
sealed interface ReaderEvent {
    data class Message(val text: String) : ReaderEvent
}

/** 带书内定位的朗读句；locator 为空时无法高亮/跟随（兑底提取路径）。 */
data class TtsSentence(val text: String, val locator: Locator?)

@OptIn(ExperimentalReadiumApi::class)
@HiltViewModel
class ReaderViewModel @Inject constructor(
    savedStateHandle: SavedStateHandle,
    @ApplicationContext private val appContext: Context,
    private val libraryRepository: LibraryRepository,
    private val preferencesRepository: PreferencesRepository,
    private val openerService: PublicationOpenerService,
    private val ttsPlayer: TtsPlayer,
    private val backgroundImageStore: BackgroundImageStore,
) : ViewModel() {

    private val bookId: Long = savedStateHandle.get<Long>(Destinations.READER_ARG_BOOK_ID) ?: -1L

        private val _uiState = MutableStateFlow<ReaderUiState>(ReaderUiState.Loading)
        val uiState: StateFlow<ReaderUiState> = _uiState.asStateFlow()

    private val _commands = MutableSharedFlow<ReaderCommand>(extraBufferCapacity = 4)
    val commands: SharedFlow<ReaderCommand> = _commands.asSharedFlow()

    private val _events = MutableSharedFlow<ReaderEvent>(extraBufferCapacity = 4)
    val events: SharedFlow<ReaderEvent> = _events.asSharedFlow()

    val ttsState: StateFlow<TtsState> = ttsPlayer.state

    /** 按应用界面语言取提示文案（applicationContext 不随 Activity 语言重建）。 */
    private fun localized(@StringRes resId: Int, vararg args: Any): String =
        AppLanguage.wrap(appContext).getString(resId, *args)

    /** 导入用户选择的图片作为背景（书架与阅读共用）。 */
    fun setBackgroundImage(uri: Uri) {
        viewModelScope.launch {
            val path = backgroundImageStore.import(uri)
            if (path == null) {
                _events.emit(ReaderEvent.Message(localized(R.string.bg_image_failed)))
                return@launch
            }
            preferencesRepository.updateReaderPreferences {
                it.copy(
                    backgroundImagePath = path,
                    libraryBackgroundMode = LibraryBackgroundMode.IMAGE,
                )
            }
        }
    }

    /** 移除背景图并删除本地文件（书架同步回退到跟随主题）。 */
    fun clearBackgroundImage() {
        viewModelScope.launch {
            backgroundImageStore.clear()
            preferencesRepository.updateReaderPreferences {
                it.copy(
                    backgroundImagePath = "",
                    libraryBackgroundMode = LibraryBackgroundMode.THEME,
                )
            }
        }
    }

    val readerPreferences: StateFlow<ReaderPreferences> =
        preferencesRepository.readerPreferences
            .stateIn(viewModelScope, SharingStarted.Eagerly, ReaderPreferences())

    val bookmarks: StateFlow<List<Bookmark>> =
        libraryRepository.observeBookmarks(bookId)
            .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyList())

    private var publication: Publication? = null
    private var tocLinks: List<Link> = emptyList()
    private var currentLocator: Locator? = null
    private var ttsSentences: List<TtsSentence> = emptyList()

    /** 当前正在朗读句的书内定位（高亮 + 画面跟随）；未朗读时为空。 */
    val ttsHighlight: StateFlow<Locator?> = ttsPlayer.state
        .map { s -> if (s.active) ttsSentences.getOrNull(s.currentIndex)?.locator else null }
        .distinctUntilChanged()
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), null)

    /** 朗读画面跟随开关：用户朗读中手动翻看时暂停跟随，恢复后画面回到当前句。 */
    private val _ttsFollowEnabled = MutableStateFlow(true)
    val ttsFollowEnabled: StateFlow<Boolean> = _ttsFollowEnabled.asStateFlow()

    /** 当前章节 href，供目录面板高亮“正在阅读”。 */
    private val _currentChapterHref = MutableStateFlow<String?>(null)
    val currentChapterHref: StateFlow<String?> = _currentChapterHref.asStateFlow()

    /** 朗读偏好：播放条上的倍速快捷键与设置页共用同一份数据。 */
    val ttsPreferences: StateFlow<TtsPreferences> =
        preferencesRepository.ttsPreferences
            .stateIn(viewModelScope, SharingStarted.Eagerly, TtsPreferences())

    init {
        loadBook()
        // TTS 偏好变化时实时应用到播放中的引擎
        viewModelScope.launch {
            preferencesRepository.ttsPreferences.collect { prefs ->
                if (ttsPlayer.state.value.active) ttsPlayer.updatePreferences(prefs)
            }
        }
    }

    private fun loadBook() {
        viewModelScope.launch {
            val book = libraryRepository.getBook(bookId)
            if (book == null) {
                _uiState.value = ReaderUiState.Error
                return@launch
            }
            libraryRepository.markOpened(bookId)

            val pub = openerService.open(File(book.filePath))
            if (pub == null) {
                _uiState.value = ReaderUiState.Error
                return@launch
            }
            publication = pub

            val initialLocator = book.locatorJson?.let { parseLocator(it) }
            val flattened = mutableListOf<Pair<Link, TocEntry>>()
            runCatching { flattenToc(pub.tableOfContents, 0, flattened) }
                .onFailure { Timber.w(it, "读取目录失败") }
            tocLinks = flattened.map { it.first }

                        _uiState.value = ReaderUiState.Content(
                book = book,
                publication = pub,
                initialLocator = initialLocator,
                toc = flattened.map { it.second },
            )
        }
    }

    /** 导航器上报当前定位，保存进度用于续读。 */
    fun onLocatorChanged(locator: Locator) {
        currentLocator = locator
        _currentChapterHref.value = locator.href.toString().substringBefore('#')
        val progress = locator.locations.totalProgression?.toFloat() ?: return
        viewModelScope.launch {
            libraryRepository.saveProgress(bookId, progress, locator.toJSON().toString())
        }
    }

    /** 进度滑杆跳转：用 Readium positions 找最接近全书的定位，无 positions 时按目录近似。 */
    fun seekTo(progress: Float) {
        val pub = publication ?: return
        viewModelScope.launch {
            val target = progress.coerceIn(0f, 1f).toDouble()
            val locator = pub.positions()
                .minByOrNull { abs((it.locations.totalProgression ?: 0.0) - target) }
                ?: tocLinks.getOrNull((target * tocLinks.lastIndex).toInt())
                    ?.let { pub.locatorFromLink(it) }
                ?: return@launch
            _commands.emit(ReaderCommand.GoTo(locator))
        }
    }

    fun goToToc(entryIndex: Int) {
        val link = tocLinks.getOrNull(entryIndex) ?: return
        val pub = publication ?: return
        val locator = pub.locatorFromLink(link) ?: return
        viewModelScope.launch { _commands.emit(ReaderCommand.GoTo(locator)) }
    }

    fun goToBookmark(bookmark: Bookmark) {
        val locator = parseLocator(bookmark.locatorJson) ?: return
        viewModelScope.launch { _commands.emit(ReaderCommand.GoTo(locator)) }
    }

    fun addBookmark() {
        val locator = currentLocator ?: return
        val progress = locator.locations.totalProgression?.toFloat() ?: 0f
        val label = locator.title?.takeIf { it.isNotBlank() }
            ?: localized(R.string.reader_bookmark_position, (progress * 100).toInt())
        viewModelScope.launch {
            libraryRepository.addBookmark(
                Bookmark(
                    bookId = bookId,
                    locatorJson = locator.toJSON().toString(),
                    label = label,
                    progress = progress,
                )
            )
        }
    }

    fun deleteBookmark(bookmark: Bookmark) {
        viewModelScope.launch { libraryRepository.deleteBookmark(bookmark.id) }
    }

    /** 阅读内快捷设置：更新全局阅读偏好并实时应用。 */
    fun updatePreferences(transform: (ReaderPreferences) -> ReaderPreferences) {
        viewModelScope.launch { preferencesRepository.updateReaderPreferences(transform) }
    }

    // ---------- TTS 朗读 ----------

    /** 从当前阅读位置附近开始朗读。 */
    fun startTts() {
                val state = _uiState.value as? ReaderUiState.Content ?: return
        val pub = publication ?: return
        viewModelScope.launch {
            if (ttsSentences.isEmpty()) {
                ttsSentences = extractSentences(pub)
            }
            if (ttsSentences.isEmpty()) {
                val message = if (state.book.format == BookFormat.PDF) {
                    localized(R.string.reader_tts_pdf_unsupported)
                } else {
                    localized(R.string.reader_tts_no_text)
                }
                _events.emit(ReaderEvent.Message(message))
                return@launch
            }
            // 优先按当前章节内定位起始句，无定位信息时退回全书进度近似
            val progress = currentLocator?.locations?.totalProgression
                ?: state.book.progress.toDouble()
            val startIndex = startIndexFor(currentLocator, progress)
            val ttsPrefs = preferencesRepository.ttsPreferences.firstOrNull() ?: TtsPreferences()
            _ttsFollowEnabled.value = true
            ttsPlayer.start(state.book.title, ttsSentences.map { it.text }, startIndex, ttsPrefs)
            TtsService.start(appContext)
        }
    }

    fun ttsPlayPause() = ttsPlayer.playPause()

    /** 播放条倍速快捷键：写回偏好后由 init 中的收集器实时应用到播放中的引擎。 */
    fun setTtsSpeed(speed: Float) {
        val target = speed.coerceIn(0.25f, 3f)
        viewModelScope.launch {
            preferencesRepository.updateTtsPreferences { it.copy(speed = target) }
        }
    }

    fun ttsNext() {
        _ttsFollowEnabled.value = true
        ttsPlayer.next()
    }

    fun ttsPrevious() {
        _ttsFollowEnabled.value = true
        ttsPlayer.previous()
    }

    fun ttsStop() {
        _ttsFollowEnabled.value = true
        ttsPlayer.stop()
    }

    /** 朗读中用户手动拖动页面：暂停画面跟随，让用户自由翻看上下文。 */
    fun onTtsUserBrowse() {
        if (ttsPlayer.state.value.active) _ttsFollowEnabled.value = false
    }

    /** 恢复画面跟随并回到当前朗读句。 */
    fun resumeTtsFollow() {
        _ttsFollowEnabled.value = true
    }

    /**
     * 朗读模式下点按正文：用点中段落的文本和字符偏移反查句子，命中则切换朗读位置。
     * @return 是否命中某句（未命中时调用方回退默认点按行为）
     */
    fun onTtsContentTapped(rawText: String, rawOffset: Int, href: String?): Boolean {
        if (!ttsPlayer.state.value.active) return false
        if (rawText.isBlank()) return false
        // 折叠空白后再匹配，DOM 文本与提取文本的空白差异不影响命中
        val text = rawText.replace(WHITESPACE, " ")
        val offset = rawText.take(rawOffset.coerceIn(0, rawText.length))
            .replace(WHITESPACE, " ").length
        // WebView 的 location.href 是完整 URL，与书内相对 href 按文件名匹配
        val tappedFile = href?.substringBefore('#')?.substringBefore('?')
            ?.substringAfterLast('/')?.let { Uri.decode(it) }
        val best = findSentenceAt(text, offset, tappedFile)
            .takeIf { it >= 0 }
            ?: findSentenceAt(text, offset, chapterFile = null)
        if (best < 0) return false
        _ttsFollowEnabled.value = true
        ttsPlayer.seekTo(best)
        return true
    }

    /** 在（可选限定章节的）句子列表里找包含点按偏移的句子，返回索引，未命中返回 -1。 */
    private fun findSentenceAt(text: String, offset: Int, chapterFile: String?): Int {
        var best = -1
        var bestDist = Int.MAX_VALUE
        for ((i, sentence) in ttsSentences.withIndex()) {
            if (chapterFile != null) {
                val sentenceFile = sentence.locator?.href?.toString()
                    ?.substringBefore('#')?.substringAfterLast('/')?.let { Uri.decode(it) }
                if (sentenceFile != null && sentenceFile != chapterFile) continue
            }
            val needle = sentence.text.replace(WHITESPACE, " ")
            val at = text.indexOf(needle)
            if (at < 0) continue
            val dist = when {
                offset < at -> at - offset
                offset >= at + needle.length -> offset - (at + needle.length) + 1
                else -> 0
            }
            if (dist < bestDist) {
                bestDist = dist
                best = i
            }
            if (dist == 0) break
        }
        return best
    }

    /** 起始句：同章节内按章内进度对齐，否则按全书进度近似。 */
    private fun startIndexFor(locator: Locator?, fallbackProgress: Double): Int {
        if (ttsSentences.isEmpty()) return 0
        if (locator != null) {
            val href = locator.href.toString()
            val progression = locator.locations.progression
            val inChapter = ttsSentences.withIndex()
                .filter { it.value.locator?.href?.toString() == href }
            if (inChapter.isNotEmpty()) {
                if (progression != null) {
                    val hit = inChapter.firstOrNull {
                        (it.value.locator?.locations?.progression ?: 0.0) >= progression
                    }
                    return (hit ?: inChapter.last()).index
                }
                return inChapter.first().index
            }
        }
        return (fallbackProgress * ttsSentences.size).toInt().coerceIn(0, ttsSentences.lastIndex)
    }

    /** 用 Readium Content 服务逐段提取并切句（每句带书内定位）；服务不可用时退回直接解析各章 HTML（无定位）。 */
    private suspend fun extractSentences(pub: Publication): List<TtsSentence> {
        val viaService = runCatching { extractWithLocators(pub) }
            .onFailure { Timber.w(it, "Content 服务提取正文失败，改用退回提取") }
            .getOrDefault(emptyList())
        if (viaService.isNotEmpty()) return viaService

        // 退回：逐章读取 HTML 资源并剥离标签（拿不到定位，仅能朗读不能跟随）
        val text = buildString {
            for (link in pub.readingOrder) {
                val mediaType = link.mediaType ?: continue
                if (!mediaType.matches(MediaType.HTML) && !mediaType.matches(MediaType.XHTML)) continue
                val html = runCatching {
                    pub.get(link)?.use { resource ->
                        resource.read().getOrNull()?.toString(Charsets.UTF_8)
                    }
                }.onFailure { Timber.w(it, "读取章节失败: ${link.href}") }.getOrNull() ?: continue
                append(stripHtml(html)).append('\n')
            }
        }
        Timber.d("退回提取正文字数: ${text.length}")
        return splitSentences(text).map { TtsSentence(it, locator = null) }
    }

    /** 逐段遍历 Content 元素，每句生成“段落定位 + 句内文字上下文”的 Locator。 */
    private suspend fun extractWithLocators(pub: Publication): List<TtsSentence> {
        val content = pub.content() ?: return emptyList()
        val result = mutableListOf<TtsSentence>()
        for (element in content.elements()) {
            val textElement = element as? Content.TextElement ?: continue
            val paragraph = textElement.text.orEmpty()
            if (paragraph.isBlank()) continue
            var searchFrom = 0
            for (sentence in splitSentences(paragraph)) {
                val at = paragraph.indexOf(sentence, searchFrom)
                    .takeIf { it >= 0 } ?: paragraph.indexOf(sentence)
                val locator = if (at >= 0) {
                    searchFrom = at + sentence.length
                    val end = at + sentence.length
                    textElement.locator.copy(
                        text = Locator.Text(
                            before = paragraph.substring((at - CONTEXT_CHARS).coerceAtLeast(0), at)
                                .ifEmpty { null },
                            highlight = sentence,
                            after = paragraph.substring(
                                end.coerceAtMost(paragraph.length),
                                (end + CONTEXT_CHARS).coerceAtMost(paragraph.length),
                            ).ifEmpty { null },
                        ),
                    )
                } else {
                    textElement.locator
                }
                result += TtsSentence(sentence, locator)
            }
        }
        return result
    }

    /** 粗剥 HTML：去除脚本/样式/标签并还原常见实体。 */
    private fun stripHtml(html: String): String = html
        .replace(Regex("(?is)<(script|style)[^>]*>.*?</\\1>"), " ")
        .replace(Regex("(?i)<(br|/p|/h[1-6]|/li|/div)[^>]*>"), "\n")
        .replace(Regex("<[^>]+>"), " ")
        .replace("&nbsp;", " ")
        .replace("&amp;", "&")
        .replace("&lt;", "<")
        .replace("&gt;", ">")
        .replace("&quot;", "\"")
        .replace("&#39;", "'")

    /**
     * 朗读切句：只在句末标点断开，把完整句子交给声学模型。
     * 之前连逗号/顿号都切，一句话被剁成好几段，每段各自起调收调，
     * 听起来就是一顿一顿的；逗号处的停顿应该由模型自己生成。
     * 数字千分位、小数点、时间和英文缩写不当作边界，否则会把读音切碎。
     */
    private fun splitSentences(text: String): List<String> {
        val pieces = text.lineSequence()
            .flatMap { splitLine(it) }
            .map { it.trim() }
            .filter { it.isNotEmpty() }
            .toList()
        if (pieces.isEmpty()) return emptyList()

        // 短片段并入相邻句，避免标题/对话被单独起停
        val merged = mutableListOf<String>()
        for (piece in pieces) {
            val last = merged.lastOrNull()
            if (last == null) {
                merged += piece
            } else if (last.length < MIN_SENTENCE_CHARS || piece.length < MIN_SENTENCE_CHARS) {
                val separator = if (isAsciiWord(last.last()) && isAsciiWord(piece.first())) " " else ""
                merged[merged.lastIndex] = last + separator + piece
            } else {
                merged += piece
            }
        }
        return merged.flatMap { splitLongSentence(it) }
            .filter { it.length > 1 }
    }

    /** 超长句在逗号/顿号处断开，不在字中间硬切，保留半句的语气。 */
    private fun splitLongSentence(sentence: String): List<String> {
        if (sentence.length <= MAX_SENTENCE_CHARS) return listOf(sentence)
        val out = mutableListOf<String>()
        var rest = sentence
        while (rest.length > MAX_SENTENCE_CHARS) {
            val window = rest.take(MAX_SENTENCE_CHARS)
            val cut = maxOf(
                window.lastIndexOfAny(charArrayOf('，', '、', '；', '：', ',', ';', ':', ' ')),
            )
            if (cut < MIN_SENTENCE_CHARS) break
            out += window.substring(0, cut + 1)
            rest = window.substring(cut + 1) + rest.substring(MAX_SENTENCE_CHARS)
        }
        out += rest
        return out
    }

    private fun splitLine(line: String): List<String> {
        val out = mutableListOf<String>()
        val sb = StringBuilder()
        for (i in line.indices) {
            val ch = line[i]
            sb.append(ch)
            val next = line.getOrNull(i + 1)
            val boundary = when (ch) {
                '。', '！', '？', '；', '…', '!', '?' -> true
                '.' -> next?.isWhitespace() == true && i > 0 &&
                    !line[i - 1].isDigit() && !isAbbreviation(line, i)
                else -> false
            }
            if (boundary) {
                out += sb.toString()
                sb.clear()
            }
        }
        if (sb.isNotBlank()) out += sb.toString()
        return out
    }

    private fun isAsciiWord(c: Char): Boolean =
        c in 'a'..'z' || c in 'A'..'Z' || c in '0'..'9'

    private fun isAbbreviation(line: String, dotIndex: Int): Boolean {
        val start = (dotIndex - 5).coerceAtLeast(0)
        return ABBREVIATIONS.any { line.substring(start, dotIndex).endsWith(it, ignoreCase = true) }
    }

    private fun parseLocator(json: String): Locator? =
        runCatching { Locator.fromJSON(JSONObject(json)) }.getOrNull()

    private fun flattenToc(links: List<Link>, depth: Int, into: MutableList<Pair<Link, TocEntry>>) {
        for (link in links) {
            into.add(link to TocEntry(link.title.orEmpty(), link.href.toString(), depth))
            if (link.children.isNotEmpty()) flattenToc(link.children, depth + 1, into)
        }
    }

    override fun onCleared() {
        super.onCleared()
        publication?.close()
        publication = null
    }

    private companion object {
        /** 句定位的前后文字上下文长度 */
        const val CONTEXT_CHARS = 24
        const val MIN_SENTENCE_CHARS = 12
        const val MAX_SENTENCE_CHARS = 120
        val ABBREVIATIONS = setOf("Mr", "Mrs", "Ms", "Dr", "Prof", "St", "vs", "etc", "e.g", "i.e")
        val WHITESPACE = Regex("\\s+")
    }
}
