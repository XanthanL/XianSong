package com.inkpage.reader.ui.reader

import android.annotation.SuppressLint
import android.content.Context
import android.content.ContextWrapper
import android.os.SystemClock
import android.view.MotionEvent
import android.view.View
import android.view.ViewConfiguration
import android.view.ViewGroup
import android.webkit.WebView
import android.widget.FrameLayout
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.viewinterop.AndroidView
import androidx.fragment.app.Fragment
import androidx.fragment.app.FragmentActivity
import androidx.fragment.app.FragmentContainerView
import androidx.fragment.app.commitNow
import com.inkpage.reader.domain.model.ReaderPreferences
import com.inkpage.reader.domain.model.ReadingProgression
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.launch
import org.json.JSONObject
import org.json.JSONTokener
import org.readium.adapter.pdfium.navigator.PdfiumEngineProvider
import org.readium.adapter.pdfium.navigator.PdfiumPreferences
import org.readium.r2.navigator.Decoration
import org.readium.r2.navigator.Navigator
import org.readium.r2.navigator.OverflowableNavigator
import org.readium.r2.navigator.VisualNavigator
import org.readium.r2.navigator.epub.EpubNavigatorFactory
import org.readium.r2.navigator.epub.EpubNavigatorFragment
import org.readium.r2.navigator.input.InputListener
import org.readium.r2.navigator.input.TapEvent
import org.readium.r2.navigator.pdf.PdfNavigatorFactory
import org.readium.r2.navigator.pdf.PdfNavigatorFragment
import org.readium.r2.shared.ExperimentalReadiumApi
import org.readium.r2.shared.publication.Locator
import org.readium.r2.shared.publication.Publication
import timber.log.Timber
import kotlin.math.abs

private const val NAVIGATOR_FRAGMENT_TAG = "readium_navigator"

/** 双击判定窗口（毫秒）与两次点按的最大间距（dp） */
private const val DOUBLE_TAP_WINDOW_MS = 300L
private const val DOUBLE_TAP_SLOP_DP = 48f

/** 单次点按的最长按下时长（毫秒），超过视为长按/拖动 */
private const val TAP_MAX_MS = 250L

/** 跨章跳转后等新章 WebView 就绪的延时（毫秒） */
private const val CHAPTER_LOAD_DELAY_MS = 600L

/** 朗读高亮的装饰分组名 */
private const val TTS_DECORATION_GROUP = "tts"

/** 当前朗读句高亮色（柔和琥珀，透明度由 Readium 高亮样式控制） */
private const val TTS_HIGHLIGHT_TINT = 0xFFFFD54F.toInt()

/**
 * 在 Compose 中承载 Readium 导航器 Fragment 的宿主。
 *
 * - EPUB/TXT（可重排）使用 [EpubNavigatorFragment]
 * - PDF 使用 [PdfNavigatorFragment]（Pdfium 引擎）
 *
 * 职责：Fragment 生命周期管理、定位上报、跳转命令执行、
 * 偏好设置实时应用、点按翻页/呼出工具栏。
 */
@OptIn(ExperimentalReadiumApi::class)
@Composable
fun ReaderNavigatorHost(
    publication: Publication,
    isPdf: Boolean,
    initialLocator: Locator?,
    preferences: ReaderPreferences,
    commands: SharedFlow<ReaderCommand>,
    ttsHighlight: StateFlow<Locator?>,
    ttsFollowEnabled: StateFlow<Boolean>,
    ttsActive: Boolean,
    onTtsTapText: (text: String, offset: Int, href: String?) -> Boolean,
    onTtsUserBrowse: () -> Unit,
    onLocatorChanged: (Locator) -> Unit,
    onCenterTap: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val context = LocalContext.current
    val activity = remember(context) { context.findFragmentActivity() }
        ?: error("ReaderNavigatorHost 必须运行在 FragmentActivity 中")
    val containerId = rememberSaveableViewId()

    var navigatorFragment by remember { mutableStateOf<Fragment?>(null) }

    // Fragment 工厂与出版物一一对应；偏好初值在创建时注入
    val fragmentFactory = remember(publication) {
        if (isPdf) {
            PdfNavigatorFactory(publication, PdfiumEngineProvider())
                .createFragmentFactory(
                    initialLocator = initialLocator,
                    initialPreferences = PdfiumPreferences(),
                    listener = null,
                )
        } else {
            EpubNavigatorFactory(publication)
                .createFragmentFactory(
                    initialLocator = initialLocator,
                    initialPreferences = ReadiumPreferencesMapper.toEpubPreferences(preferences),
                    listener = null,
                )
        }
    }

    // 朗读中手动翻看的检测开关与回调（供下方视图工厂的触摸观察者读取最新值）
    val ttsBrowseDetectEnabled by rememberUpdatedState(ttsActive)
    val latestTtsUserBrowse by rememberUpdatedState(onTtsUserBrowse)

    // 双击跳读：在外层观察者用原始触摸事件检测（WebView 手势体系下
    // Readium 的 onTap 对双击不一定回调两次），命中后记录时间戳
    // 供 InputListener 放弃延迟执行的单击默认动作
    val tapCoordinator = remember { TtsTapCoordinator() }
    val latestTtsTap by rememberUpdatedState(onTtsTapText)
    val hostScope = rememberCoroutineScope()
    val latestOnDoubleTap by rememberUpdatedState<(Float, Float) -> Unit>({ x, y ->
        tapCoordinator.lastDoubleTapAt = SystemClock.uptimeMillis()
        val epub = navigatorFragment as? EpubNavigatorFragment
        if (epub != null) {
            val density = context.resources.displayMetrics.density
            hostScope.launch {
                runCatching { seekTtsAtPoint(epub, x / density, y / density, latestTtsTap) }
                    .onFailure { Timber.w(it, "朗读双击定位失败") }
            }
        }
    })

    AndroidView(
        modifier = modifier,
        factory = { ctx ->
            // 外层容器被动观察触摸（不拦截不消费）：朗读中拖动超过阈值视为“用户在翻看”，暂停画面跟随；
            // 朗读中的双击在这里检测（两次快速点按，无拖动），命中则跳读到点中的句子
            object : FrameLayout(ctx) {
                private val touchSlop = ViewConfiguration.get(ctx).scaledTouchSlop
                private val doubleTapSlopPx = DOUBLE_TAP_SLOP_DP * ctx.resources.displayMetrics.density
                private var downX = 0f
                private var downY = 0f
                private var downAt = 0L
                private var dragging = false
                private var lastTapAt = 0L
                private var lastTapX = 0f
                private var lastTapY = 0f

                override fun dispatchTouchEvent(ev: MotionEvent): Boolean {
                    when (ev.actionMasked) {
                        MotionEvent.ACTION_DOWN -> {
                            downX = ev.x
                            downY = ev.y
                            downAt = ev.eventTime
                            dragging = false
                        }
                        MotionEvent.ACTION_MOVE -> {
                            if (abs(ev.x - downX) > touchSlop || abs(ev.y - downY) > touchSlop) {
                                dragging = true
                                if (ttsBrowseDetectEnabled) latestTtsUserBrowse()
                            }
                        }
                        MotionEvent.ACTION_UP -> {
                            val isTap = !dragging && ev.eventTime - downAt <= TAP_MAX_MS
                            if (isTap && ttsBrowseDetectEnabled) {
                                val isDouble = ev.eventTime - lastTapAt <= DOUBLE_TAP_WINDOW_MS &&
                                    abs(ev.x - lastTapX) <= doubleTapSlopPx &&
                                    abs(ev.y - lastTapY) <= doubleTapSlopPx
                                if (isDouble) {
                                    lastTapAt = 0L
                                    latestOnDoubleTap(ev.x, ev.y)
                                } else {
                                    lastTapAt = ev.eventTime
                                    lastTapX = ev.x
                                    lastTapY = ev.y
                                }
                            }
                        }
                    }
                    return super.dispatchTouchEvent(ev)
                }
            }.apply {
                addView(
                    FragmentContainerView(ctx).apply { id = containerId },
                    ViewGroup.LayoutParams(
                        ViewGroup.LayoutParams.MATCH_PARENT,
                        ViewGroup.LayoutParams.MATCH_PARENT,
                    ),
                )
            }
        },
    )

    DisposableEffect(fragmentFactory) {
        val fm = activity.supportFragmentManager
        fm.fragmentFactory = fragmentFactory

        val fragmentClassName = if (isPdf) {
            PdfNavigatorFragment::class.java.name
        } else {
            EpubNavigatorFragment::class.java.name
        }

        val fragment = fm.findFragmentByTag(NAVIGATOR_FRAGMENT_TAG)
            ?: fm.fragmentFactory
                .instantiate(context.classLoader, fragmentClassName)
                .also { newFragment ->
                    runCatching {
                        fm.commitNow {
                            setReorderingAllowed(true)
                            add(containerId, newFragment, NAVIGATOR_FRAGMENT_TAG)
                        }
                    }.onFailure { Timber.e(it, "添加导航器 Fragment 失败") }
                }
        navigatorFragment = fragment

        onDispose {
            navigatorFragment = null
            if (!fm.isDestroyed) {
                runCatching {
                    fm.beginTransaction().remove(fragment).commitNowAllowingStateLoss()
                }
            }
        }
    }

    // 点按手势：翻页模式下左右 1/4 翻页、中间呼出工具栏；
    // 滚动模式下两侧不再翻页（易误触跳章），点按一律只切换工具栏；
    // 朗读模式下单击延迟一个双击窗口执行，若窗口内外层观察者报了双击（跳读）则放弃默认动作
    val isTtsActive by rememberUpdatedState(ttsActive)
    val isScrollMode by rememberUpdatedState(preferences.progression == ReadingProgression.SCROLL)
    LaunchedEffect(navigatorFragment) {
        val fragment = navigatorFragment ?: return@LaunchedEffect
        val scope = this
        (fragment as? VisualNavigator)?.addInputListener(object : InputListener {
            override fun onTap(event: TapEvent): Boolean {
                val width = fragment.view?.width ?: return false
                val defaultAction: () -> Unit = {
                    when {
                        isScrollMode -> onCenterTap()
                        event.point.x < width * 0.25f ->
                            (fragment as? OverflowableNavigator)?.goBackward(animated = true)
                        event.point.x > width * 0.75f ->
                            (fragment as? OverflowableNavigator)?.goForward(animated = true)
                        else -> onCenterTap()
                    }
                }
                if (isTtsActive) {
                    scope.launch {
                        delay(DOUBLE_TAP_WINDOW_MS + 50)
                        val sinceDouble = SystemClock.uptimeMillis() - tapCoordinator.lastDoubleTapAt
                        if (sinceDouble > DOUBLE_TAP_WINDOW_MS + 200) defaultAction()
                    }
                    return true
                }
                defaultAction()
                return true
            }
        })
    }

    // 朗读跟随：高亮当前句；仅在跟随开启时移动画面——滚动模式下把句子
    // 平滑滚到屏幕中部（go() 会把句子顶到第一行，被顶部工具栏遮挡），
    // 翻页模式仍用 go() 按页定位；用户手动翻看时只更新高亮不抢画面；停止朗读时清除高亮
    LaunchedEffect(navigatorFragment) {
        val epub = navigatorFragment as? EpubNavigatorFragment ?: return@LaunchedEffect
        combine(ttsHighlight, ttsFollowEnabled) { locator, follow -> locator to follow }
            .collect { (locator, follow) ->
                if (locator == null) {
                    epub.applyDecorations(emptyList(), group = TTS_DECORATION_GROUP)
                } else {
                    epub.applyDecorations(
                        listOf(
                            Decoration(
                                id = "tts_current_sentence",
                                locator = locator,
                                style = Decoration.Style.Highlight(tint = TTS_HIGHLIGHT_TINT),
                            )
                        ),
                        group = TTS_DECORATION_GROUP,
                    )
                    if (follow) followTtsSentence(epub, locator, isScrollMode)
                }
            }
    }

    // 上报当前定位（保存进度）
    LaunchedEffect(navigatorFragment) {
        val navigator = navigatorFragment as? Navigator ?: return@LaunchedEffect
        navigator.currentLocator.collect { locator -> onLocatorChanged(locator) }
    }

    // 执行跳转命令（目录/书签）
    LaunchedEffect(navigatorFragment) {
        val navigator = navigatorFragment as? Navigator ?: return@LaunchedEffect
        commands.collect { command ->
            when (command) {
                is ReaderCommand.GoTo -> navigator.go(command.locator, animated = true)
            }
        }
    }

    // 偏好变化时实时应用到 EPUB 渲染（snapshotFlow 持续监听，避免重组时机问题）
    val latestPreferences by rememberUpdatedState(preferences)
    LaunchedEffect(navigatorFragment) {
        val epubNavigator = navigatorFragment as? EpubNavigatorFragment ?: return@LaunchedEffect
        snapshotFlow { latestPreferences }.collect { prefs ->
            Timber.d("实时应用阅读偏好: theme=%s fontSize=%d", prefs.theme, prefs.fontSizePercent)
            epubNavigator.submitPreferences(ReadiumPreferencesMapper.toEpubPreferences(prefs))
        }
    }

    // 滚动模式下的不间断翻章：Readium 只在章节内连续滚动，到章节边界后
    // 继续拖动不会自动翻章；这里监听边界拉动手势，超过阈值时衔接上/下一章
    LaunchedEffect(navigatorFragment) {
        val fragment = navigatorFragment as? EpubNavigatorFragment ?: return@LaunchedEffect
        val turner = EdgePullPageTurner(
            thresholdPx = 72 * context.resources.displayMetrics.density,
        ) { forward ->
            val overflowable = fragment as? OverflowableNavigator
            if (forward) overflowable?.goForward(animated = true)
            else overflowable?.goBackward(animated = true)
        }
        combine(
            fragment.currentLocator.map { it.href.toString() }.distinctUntilChanged(),
            snapshotFlow { latestPreferences.progression },
        ) { _, progression -> progression }.collect { progression ->
            // 等相邻章节的 WebView 创建完成后统一挂接/摘除
            delay(300)
            val listener = turner.takeIf { progression == ReadingProgression.SCROLL }
            fragment.view?.let { root -> setEdgePullListener(root, listener) }
        }
    }
}

@Composable
private fun rememberSaveableViewId(): Int =
    androidx.compose.runtime.saveable.rememberSaveable { View.generateViewId() }

/** 递归为宿主内所有 WebView（含预创建的相邻章节）挂接/摘除边界拉动监听。 */
@SuppressLint("ClickableViewAccessibility")
private fun setEdgePullListener(view: View, listener: View.OnTouchListener?) {
    when (view) {
        is WebView -> view.setOnTouchListener(listener)
        is ViewGroup -> for (i in 0 until view.childCount) {
            setEdgePullListener(view.getChildAt(i), listener)
        }
    }
}

/**
 * 章节边界拉动翻章手势：滑到底后继续上拉超过阈值 → 下一章；
 * 滑到顶后继续下拉 → 上一章。始终不消费事件，正常滚动不受影响；
 * 只累计“已处于边界时”的拖动距离，避免一次长滑误触。
 */
private class EdgePullPageTurner(
    private val thresholdPx: Float,
    private val onTurn: (forward: Boolean) -> Unit,
) : View.OnTouchListener {

    private var lastY = 0f
    private var pullUp = 0f
    private var pullDown = 0f
    private var triggered = false
    private var lastTurnAt = 0L

    override fun onTouch(v: View, event: MotionEvent): Boolean {
        when (event.actionMasked) {
            MotionEvent.ACTION_DOWN -> {
                lastY = event.y
                pullUp = 0f
                pullDown = 0f
                triggered = false
            }
            MotionEvent.ACTION_MOVE -> {
                val dy = event.y - lastY
                lastY = event.y
                if (!triggered) {
                    when {
                        dy < 0 && !v.canScrollVertically(1) -> {
                            pullUp += -dy
                            pullDown = 0f
                        }
                        dy > 0 && !v.canScrollVertically(-1) -> {
                            pullDown += dy
                            pullUp = 0f
                        }
                        else -> {
                            pullUp = 0f
                            pullDown = 0f
                        }
                    }
                    val now = SystemClock.uptimeMillis()
                    if (now - lastTurnAt > TURN_COOLDOWN_MS) {
                        if (pullUp >= thresholdPx) {
                            triggered = true
                            lastTurnAt = now
                            onTurn(true)
                        } else if (pullDown >= thresholdPx) {
                            triggered = true
                            lastTurnAt = now
                            onTurn(false)
                        }
                    }
                }
            }
            MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> {
                pullUp = 0f
                pullDown = 0f
                triggered = false
            }
        }
        // 不消费事件，WebView 照常处理滚动/点按
        return false
    }

    private companion object {
        /** 两次翻章的最小间隔，防止边界回弹连续触发 */
        const val TURN_COOLDOWN_MS = 600L
    }
}

private fun Context.findFragmentActivity(): FragmentActivity? {
    var current: Context? = this
    while (current is ContextWrapper) {
        if (current is FragmentActivity) return current
        current = current.baseContext
    }
    return null
}

/** 外层双击检测与 InputListener 单击默认动作之间的协调状态。 */
private class TtsTapCoordinator {
    @Volatile
    var lastDoubleTapAt = 0L
}

/**
 * 朗读跟随当前句：滚动模式下把句子平滑滚到屏幕中部；
 * 句子不在当前章 DOM 里（跨章）时先 go() 跳章再补一次居中；
 * 翻页模式直接 go() 按页定位。
 */
@OptIn(ExperimentalReadiumApi::class)
private suspend fun followTtsSentence(
    epub: EpubNavigatorFragment,
    locator: Locator,
    scrollMode: Boolean,
) {
    // 句子仍在舒适视区内就不动画面：逐句 go()/scrollBy() 会让正文一直追着朗读跑，
    // 既是主要卡顿源，也让眼睛无法稳定停留在一行上。
    val rect = readSentenceRect(epub, locator)
    if (rect != null && rect.isComfortable(scrollMode)) return
    if (!scrollMode) {
        epub.go(locator, animated = true)
        return
    }
    if (rect != null && centerSentence(epub, rect)) return
    epub.go(locator, animated = true)
    delay(CHAPTER_LOAD_DELAY_MS)
    centerTtsSentence(epub, locator)
}

private data class SentenceRect(val top: Float, val bottom: Float, val viewport: Float) {
    fun isComfortable(scrollMode: Boolean): Boolean {
        // 滚动模式给工具栏和底部播放条留更多余量；翻页模式只避开真正出界
        val topGuard = if (scrollMode) 0.18f else 0.08f
        val bottomGuard = if (scrollMode) 0.80f else 0.92f
        return top >= viewport * topGuard && bottom <= viewport * bottomGuard
    }
}

/** 在当前章 DOM 中读取句首片段的位置，作为“是否已在舒适区”和滚动目标的依据。 */
@OptIn(ExperimentalReadiumApi::class)
private suspend fun readSentenceRect(
    epub: EpubNavigatorFragment,
    locator: Locator,
): SentenceRect? {
    val sentence = locator.text.highlight?.trim().orEmpty()
    if (sentence.isEmpty()) return null
    // 句首片段作检索锚点：长句可能被行内标签拆到多个文本节点，短锚点命中率更高
    val needle = JSONObject.quote(sentence.take(16))
    val script = """
        (function() {
            try {
                var needle = $needle;
                var walker = document.createTreeWalker(document.body, NodeFilter.SHOW_TEXT);
                var node;
                while ((node = walker.nextNode())) {
                    var idx = node.textContent.indexOf(needle);
                    if (idx < 0) continue;
                    var range = document.createRange();
                    range.setStart(node, idx);
                    range.setEnd(node, Math.min(idx + needle.length, node.textContent.length));
                    var rect = range.getBoundingClientRect();
                    return JSON.stringify({
                        top: rect.top, bottom: rect.bottom, vh: window.innerHeight
                    });
                }
                return null;
            } catch (e) { return null; }
        })();
    """.trimIndent()
    val raw = epub.evaluateJavascript(script) ?: return null
    if (raw == "null") return null
    val json = runCatching { JSONTokener(raw).nextValue() as? String }.getOrNull() ?: return null
    val obj = runCatching { JSONObject(json) }.getOrNull() ?: return null
    return SentenceRect(
        top = obj.optDouble("top", Double.NaN).toFloat(),
        bottom = obj.optDouble("bottom", Double.NaN).toFloat(),
        viewport = obj.optDouble("vh", Double.NaN).toFloat(),
    ).takeIf { it.viewport > 0f && it.top.isFinite() && it.bottom.isFinite() }
}

/** 只在目标离开舒适区时平滑滚动一次，避免逐句连续动画。 */
@OptIn(ExperimentalReadiumApi::class)
private suspend fun centerSentence(epub: EpubNavigatorFragment, rect: SentenceRect): Boolean {
    val delta = (rect.top + rect.bottom) / 2 - rect.viewport / 2
    if (abs(delta) > 4) {
        epub.evaluateJavascript(
            "window.scrollBy({top: $delta, left: 0, behavior: 'smooth'});"
        )
    }
    return true
}

@OptIn(ExperimentalReadiumApi::class)
private suspend fun centerTtsSentence(
    epub: EpubNavigatorFragment,
    locator: Locator,
): Boolean {
    val rect = readSentenceRect(epub, locator) ?: return false
    return centerSentence(epub, rect)
}

/**
 * 朗读模式下的点按定位：用 caretRangeFromPoint 取点中段落的文本与字符偏移，
 * 交给 ViewModel 反查句子并跳读。坐标为 CSS 像素（视图像素 / density）。
 */
@OptIn(ExperimentalReadiumApi::class)
private suspend fun seekTtsAtPoint(
    epub: EpubNavigatorFragment,
    cssX: Float,
    cssY: Float,
    onTapText: (text: String, offset: Int, href: String?) -> Boolean,
): Boolean {
    val script = """
        (function() {
            try {
                var range = document.caretRangeFromPoint($cssX, $cssY);
                if (!range) return null;
                var node = range.startContainer;
                var el = node.nodeType === 3 ? node.parentElement : node;
                var BLOCKS = ['P','DIV','LI','BLOCKQUOTE','H1','H2','H3','H4','H5','H6','TD','PRE','SECTION','ARTICLE','BODY'];
                while (el && el.parentElement && BLOCKS.indexOf(el.tagName) < 0) el = el.parentElement;
                if (!el) return null;
                var probe = document.createRange();
                probe.selectNodeContents(el);
                probe.setEnd(range.startContainer, range.startOffset);
                return JSON.stringify({
                    text: el.textContent || '',
                    offset: probe.toString().length,
                    href: window.location.href
                });
            } catch (e) { return null; }
        })();
    """.trimIndent()
    val raw = epub.evaluateJavascript(script) ?: return false
    if (raw == "null") return false
    // evaluateJavascript 返回 JSON 编码后的字符串，需先解引号再解对象
    val json = runCatching { JSONTokener(raw).nextValue() as? String }.getOrNull() ?: return false
    val obj = runCatching { JSONObject(json) }.getOrNull() ?: return false
    val text = obj.optString("text")
    val offset = obj.optInt("offset", 0)
    val href = obj.optString("href").takeIf { it.isNotBlank() }
    return onTapText(text, offset, href)
}
