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
import kotlinx.coroutines.Job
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

    AndroidView(
        modifier = modifier,
        factory = { ctx ->
            // 外层容器被动观察触摸（不拦截不消费）：朗读中拖动超过阈值视为“用户在翻看”，暂停画面跟随
            object : FrameLayout(ctx) {
                private val touchSlop = ViewConfiguration.get(ctx).scaledTouchSlop
                private var downX = 0f
                private var downY = 0f

                override fun dispatchTouchEvent(ev: MotionEvent): Boolean {
                    when (ev.actionMasked) {
                        MotionEvent.ACTION_DOWN -> {
                            downX = ev.x
                            downY = ev.y
                        }
                        MotionEvent.ACTION_MOVE -> {
                            if (ttsBrowseDetectEnabled &&
                                (abs(ev.x - downX) > touchSlop || abs(ev.y - downY) > touchSlop)
                            ) {
                                latestTtsUserBrowse()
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
    // 朗读模式下双击某句 = 跳读到该句，单击仍走默认行为（延迟一个双击窗口执行）
    val isTtsActive by rememberUpdatedState(ttsActive)
    val latestTtsTap by rememberUpdatedState(onTtsTapText)
    val isScrollMode by rememberUpdatedState(preferences.progression == ReadingProgression.SCROLL)
    LaunchedEffect(navigatorFragment) {
        val fragment = navigatorFragment ?: return@LaunchedEffect
        val density = context.resources.displayMetrics.density
        val scope = this
        (fragment as? VisualNavigator)?.addInputListener(object : InputListener {
            // 手动检测双击：Readium 的 InputListener 只回调单次 TapEvent
            private var lastTapAt = 0L
            private var lastTapX = 0f
            private var lastTapY = 0f
            private var pendingSingleTap: Job? = null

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
                val epub = fragment as? EpubNavigatorFragment
                if (isTtsActive && epub != null) {
                    val now = SystemClock.uptimeMillis()
                    val slopPx = DOUBLE_TAP_SLOP_DP * density
                    val isDoubleTap = now - lastTapAt <= DOUBLE_TAP_WINDOW_MS &&
                        abs(event.point.x - lastTapX) <= slopPx &&
                        abs(event.point.y - lastTapY) <= slopPx
                    lastTapX = event.point.x
                    lastTapY = event.point.y
                    if (isDoubleTap) {
                        // 第二击：取消待执行的单击动作，跳读到点中的句子
                        lastTapAt = 0L
                        pendingSingleTap?.cancel()
                        pendingSingleTap = null
                        scope.launch {
                            runCatching {
                                seekTtsAtPoint(epub, event.point.x / density, event.point.y / density, latestTtsTap)
                            }.onFailure { Timber.w(it, "朗读双击定位失败") }
                        }
                    } else {
                        // 第一击：等一个双击窗口，没有第二击再执行默认翻页/呼出工具栏
                        lastTapAt = now
                        pendingSingleTap?.cancel()
                        pendingSingleTap = scope.launch {
                            delay(DOUBLE_TAP_WINDOW_MS)
                            defaultAction()
                        }
                    }
                    return true
                }
                defaultAction()
                return true
            }
        })
    }

    // 朗读跟随：高亮当前句；仅在跟随开启时把画面移到所在位置，
    // 用户手动翻看时只更新高亮不抢画面；停止朗读时清除高亮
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
                    if (follow) epub.go(locator, animated = true)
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
