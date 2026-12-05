package com.inkpage.reader.ui.reader

import android.Manifest
import android.app.Activity
import android.content.pm.PackageManager
import android.os.Build
import android.view.WindowManager
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.ListAlt
import androidx.compose.material.icons.automirrored.filled.VolumeUp
import androidx.compose.material.icons.filled.BookmarkAdd
import androidx.compose.material.icons.filled.Bookmarks
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.MyLocation
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.ListItem
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.Slider
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import coil.compose.AsyncImage
import com.inkpage.reader.R
import com.inkpage.reader.domain.model.Bookmark
import com.inkpage.reader.domain.model.BookFormat
import com.inkpage.reader.domain.model.ReaderPreferences
import com.inkpage.reader.domain.model.TocEntry
import com.inkpage.reader.ui.components.GlassSurface
import com.inkpage.reader.ui.theme.Motion
import com.inkpage.reader.ui.theme.motionDuration
import com.inkpage.reader.ui.theme.rememberMotionScale
import androidx.core.content.ContextCompat
import kotlinx.coroutines.launch
import java.io.File

/** 阅读器内弹出的面板类型。 */
private enum class ReaderSheet { NONE, TOC, BOOKMARKS, SETTINGS }

/**
 * 阅读器页面：沉浸式阅读 + 可隐藏工具栏 + 目录/书签/设置面板。
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ReaderScreen(
    onBack: () -> Unit,
    viewModel: ReaderViewModel = hiltViewModel(),
) {
    val uiState by viewModel.uiState.collectAsStateWithLifecycle()
    val preferences by viewModel.readerPreferences.collectAsStateWithLifecycle()
    val bookmarks by viewModel.bookmarks.collectAsStateWithLifecycle()
    val ttsState by viewModel.ttsState.collectAsStateWithLifecycle()
    val ttsFollowEnabled by viewModel.ttsFollowEnabled.collectAsStateWithLifecycle()
    val ttsPrefs by viewModel.ttsPreferences.collectAsStateWithLifecycle()
    val currentChapterHref by viewModel.currentChapterHref.collectAsStateWithLifecycle()

    val motionScale = rememberMotionScale()
    val enterMs = motionDuration(Motion.ENTER_MS, motionScale)
    val exitMs = motionDuration(Motion.EXIT_MS, motionScale)

    var toolbarVisible by rememberSaveable { mutableStateOf(true) }
    var activeSheet by remember { mutableStateOf(ReaderSheet.NONE) }
    val snackbarHostState = remember { SnackbarHostState() }
    val scope = rememberCoroutineScope()

    // 一次性事件（提示消息）
    LaunchedEffect(Unit) {
        viewModel.events.collect { event ->
            when (event) {
                is ReaderEvent.Message -> snackbarHostState.showSnackbar(event.text)
            }
        }
    }

    // TTS 引擎异常时明确提示，避免“播放条在转但没声音”的静默失败
    val engineErrorText = stringResource(R.string.reader_engine_error)
    LaunchedEffect(ttsState.engineError) {
        if (ttsState.engineError) {
            snackbarHostState.showSnackbar(engineErrorText)
        }
    }

    // 亮度与常亮：应用到窗口，退出阅读器时恢复
    val context = LocalContext.current

    // Android 13+ 通知权限（TTS 前台服务通知）；拒绝不影响播放
    val notificationPermissionLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.RequestPermission()
    ) { viewModel.startTts() }
    val startTtsWithPermission = {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU &&
            ContextCompat.checkSelfPermission(context, Manifest.permission.POST_NOTIFICATIONS)
            != PackageManager.PERMISSION_GRANTED
        ) {
            notificationPermissionLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
        } else {
            viewModel.startTts()
        }
    }

    // 背景图选择器（系统相册/文件）
    val backgroundPickerLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.GetContent()
    ) { uri -> uri?.let(viewModel::setBackgroundImage) }

    DisposableEffect(preferences.brightness, preferences.keepScreenOn) {
        val window = (context as? Activity)?.window
        val originalBrightness = window?.attributes?.screenBrightness
        window?.let { w ->
            w.attributes = w.attributes.apply {
                screenBrightness = if (preferences.brightness < 0f) {
                    WindowManager.LayoutParams.BRIGHTNESS_OVERRIDE_NONE
                } else {
                    preferences.brightness.coerceIn(0.02f, 1f)
                }
            }
            if (preferences.keepScreenOn) {
                w.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
            } else {
                w.clearFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
            }
        }
        onDispose {
            window?.let { w ->
                w.attributes = w.attributes.apply {
                    screenBrightness = originalBrightness
                        ?: WindowManager.LayoutParams.BRIGHTNESS_OVERRIDE_NONE
                }
                w.clearFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
            }
        }
    }

    when (val state = uiState) {
        ReaderUiState.Loading -> LoadingContent()

        ReaderUiState.Error -> ErrorContent(onBack)

        is ReaderUiState.Content -> {
            var progress by remember { mutableFloatStateOf(state.book.progress) }

            // 开书渐现：只做透明度过渡，时长收进 Motion token
            var contentAppeared by remember { mutableStateOf(false) }
            LaunchedEffect(Unit) { contentAppeared = true }
            val contentAlpha by animateFloatAsState(
                targetValue = if (contentAppeared) 1f else 0f,
                animationSpec = tween(
                    durationMillis = motionDuration(Motion.CONTENT_MS, motionScale),
                    easing = Motion.EaseOut,
                ),
                label = "readerContentFade",
            )

            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .graphicsLayer { alpha = contentAlpha },
            ) {
                ReaderNavigatorHost(
                    publication = state.publication,
                    isPdf = state.book.format == BookFormat.PDF,
                    initialLocator = state.initialLocator,
                    preferences = preferences,
                    commands = viewModel.commands,
                    ttsHighlight = viewModel.ttsHighlight,
                    ttsFollowEnabled = viewModel.ttsFollowEnabled,
                    ttsActive = ttsState.active,
                    onTtsTapText = viewModel::onTtsContentTapped,
                    onTtsUserBrowse = viewModel::onTtsUserBrowse,
                    onLocatorChanged = { locator ->
                        viewModel.onLocatorChanged(locator)
                        locator.locations.totalProgression?.let { progress = it.toFloat() }
                    },
                    onCenterTap = { toolbarVisible = !toolbarVisible },
                    modifier = Modifier.fillMaxSize(),
                )

                // 纹理层直接压在 WebView 上，会同时把正文往图片颜色上拉。
                // 把浓度上限收到 0.3、默认 0.1：仍有纸纹，但不会把字色洗灰。
                if (preferences.backgroundImagePath.isNotBlank()) {
                    AsyncImage(
                        model = File(preferences.backgroundImagePath),
                        contentDescription = null,
                        contentScale = ContentScale.Crop,
                        alpha = preferences.backgroundImageAlpha.coerceAtMost(
                            ReaderPreferences.BG_ALPHA_MAX,
                        ),
                        modifier = Modifier.fillMaxSize(),
                    )
                }

                // 顶部工具栏
                AnimatedVisibility(
                    visible = toolbarVisible,
                    enter = fadeIn(tween(enterMs, easing = Motion.EaseOut)) +
                        slideInVertically(tween(enterMs, easing = Motion.EaseOut)) {
                            -(it / 3 * motionScale).toInt()
                        },
                    exit = fadeOut(tween(exitMs, easing = Motion.EaseOut)) +
                        slideOutVertically(tween(exitMs, easing = Motion.EaseOut)) {
                            -(it / 3 * motionScale).toInt()
                        },
                    modifier = Modifier.align(Alignment.TopCenter),
                ) {
                    GlassSurface {
                        TopAppBar(
                            title = {
                                Text(
                                    state.book.title,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                    style = MaterialTheme.typography.titleMedium,
                                )
                            },
                            navigationIcon = {
                                IconButton(onClick = onBack) {
                                    Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = stringResource(R.string.common_back))
                                }
                            },
                            actions = {
                                IconButton(onClick = {
                                    viewModel.addBookmark()
                                    scope.launch {
                                        snackbarHostState.showSnackbar(
                                            context.getString(R.string.reader_bookmark_added)
                                        )
                                    }
                                }) {
                                    Icon(
                                        Icons.Default.BookmarkAdd,
                                        contentDescription = stringResource(R.string.reader_add_bookmark),
                                    )
                                }
                            },
                            colors = TopAppBarDefaults.topAppBarColors(
                                containerColor = Color.Transparent,
                            ),
                        )
                    }
                }

                // 底部：朗读激活时显示播放条（手动翻看时叠加“回到朗读位置”按钮），否则显示工具栏
                if (ttsState.active) {
                    Column(
                        modifier = Modifier.align(Alignment.BottomCenter),
                        horizontalAlignment = Alignment.CenterHorizontally,
                    ) {
                        AnimatedVisibility(
                            visible = !ttsFollowEnabled,
                            enter = fadeIn(tween(enterMs, easing = Motion.EaseOut)) +
                                slideInVertically(tween(enterMs, easing = Motion.EaseOut)) {
                                    (it / 4 * motionScale).toInt()
                                },
                            exit = fadeOut(tween(exitMs, easing = Motion.EaseOut)) +
                                slideOutVertically(tween(exitMs, easing = Motion.EaseOut)) {
                                    (it / 4 * motionScale).toInt()
                                },
                        ) {
                            FilledTonalButton(
                                onClick = viewModel::resumeTtsFollow,
                                modifier = Modifier.padding(bottom = 8.dp),
                            ) {
                                Icon(
                                    Icons.Default.MyLocation,
                                    contentDescription = null,
                                    modifier = Modifier.padding(end = 6.dp),
                                )
                                Text(stringResource(R.string.tts_back_to_position))
                            }
                        }
                        TtsPlaybackBar(
                            state = ttsState,
                            speed = ttsPrefs.speed,
                            onSpeedChange = viewModel::setTtsSpeed,
                            onPlayPause = viewModel::ttsPlayPause,
                            onPrevious = viewModel::ttsPrevious,
                            onNext = viewModel::ttsNext,
                            onStop = viewModel::ttsStop,
                        )
                    }
                } else {
                    AnimatedVisibility(
                        visible = toolbarVisible,
                        enter = fadeIn(tween(enterMs, easing = Motion.EaseOut)) +
                            slideInVertically(tween(enterMs, easing = Motion.EaseOut)) {
                                (it / 3 * motionScale).toInt()
                            },
                        exit = fadeOut(tween(exitMs, easing = Motion.EaseOut)) +
                            slideOutVertically(tween(exitMs, easing = Motion.EaseOut)) {
                                (it / 3 * motionScale).toInt()
                            },
                        modifier = Modifier.align(Alignment.BottomCenter),
                    ) {
                        ReaderBottomBar(
                            progress = progress,
                            onSeek = viewModel::seekTo,
                            onTocClick = { activeSheet = ReaderSheet.TOC },
                            onBookmarksClick = { activeSheet = ReaderSheet.BOOKMARKS },
                            onSettingsClick = { activeSheet = ReaderSheet.SETTINGS },
                            onTtsClick = startTtsWithPermission,
                        )
                    }
                }

                SnackbarHost(
                    hostState = snackbarHostState,
                    modifier = Modifier
                        .align(Alignment.BottomCenter)
                        .padding(bottom = 88.dp),
                )
            }

            // 弹出面板
            if (activeSheet != ReaderSheet.NONE) {
                val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
                ModalBottomSheet(
                    onDismissRequest = { activeSheet = ReaderSheet.NONE },
                    sheetState = sheetState,
                ) {
                    when (activeSheet) {
                        ReaderSheet.TOC -> TocSheetContent(
                            toc = state.toc,
                            currentHref = currentChapterHref,
                            onEntryClick = { index ->
                                viewModel.goToToc(index)
                                activeSheet = ReaderSheet.NONE
                            },
                        )

                        ReaderSheet.BOOKMARKS -> BookmarksSheetContent(
                            bookmarks = bookmarks,
                            onBookmarkClick = { bookmark ->
                                viewModel.goToBookmark(bookmark)
                                activeSheet = ReaderSheet.NONE
                            },
                            onDeleteClick = viewModel::deleteBookmark,
                        )

                        ReaderSheet.SETTINGS -> ReaderSettingsSheetContent(
                            preferences = preferences,
                            onUpdate = viewModel::updatePreferences,
                            onPickBackgroundImage = { backgroundPickerLauncher.launch("image/*") },
                            onClearBackgroundImage = viewModel::clearBackgroundImage,
                        )

                        ReaderSheet.NONE -> Unit
                    }
                }
            }
        }
    }
}

@Composable
private fun LoadingContent() {
    Column(
        modifier = Modifier.fillMaxSize(),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center,
    ) {
        CircularProgressIndicator()
        Text(
            stringResource(R.string.reader_loading),
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.padding(top = 16.dp),
        )
    }
}

@Composable
private fun ErrorContent(onBack: () -> Unit) {
    Column(
        modifier = Modifier.fillMaxSize(),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center,
    ) {
        Text(
            stringResource(R.string.reader_open_failed),
            style = MaterialTheme.typography.titleMedium,
        )
        TextButton(onClick = onBack, modifier = Modifier.padding(top = 8.dp)) {
            Text(stringResource(R.string.reader_back_to_library))
        }
    }
}

@Composable
private fun ReaderBottomBar(
    progress: Float,
    onSeek: (Float) -> Unit,
    onTocClick: () -> Unit,
    onBookmarksClick: () -> Unit,
    onSettingsClick: () -> Unit,
    onTtsClick: () -> Unit,
) {
    // 拖动期间用本地值，避免翻页上报的 progress 把手指下的滑块抢回去
    var sliderValue by remember { mutableFloatStateOf(progress) }
    var dragging by remember { mutableStateOf(false) }
    LaunchedEffect(progress) {
        if (!dragging) sliderValue = progress
    }

    GlassSurface(
        shape = RoundedCornerShape(topStart = 12.dp, topEnd = 12.dp),
        modifier = Modifier.fillMaxWidth(),
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .navigationBarsPadding()
                .padding(horizontal = 12.dp, vertical = 2.dp),
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Slider(
                    value = sliderValue,
                    onValueChange = {
                        dragging = true
                        sliderValue = it
                    },
                    onValueChangeFinished = {
                        dragging = false
                        onSeek(sliderValue)
                    },
                    modifier = Modifier.weight(1f),
                )
                Text(
                    "${(sliderValue * 100).toInt()}%",
                    style = MaterialTheme.typography.labelLarge,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(start = 4.dp),
                )
            }
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceEvenly,
            ) {
                IconButton(onClick = onTocClick) {
                    Icon(
                        Icons.AutoMirrored.Filled.ListAlt,
                        contentDescription = stringResource(R.string.reader_toc),
                    )
                }
                IconButton(onClick = onBookmarksClick) {
                    Icon(
                        Icons.Default.Bookmarks,
                        contentDescription = stringResource(R.string.reader_bookmarks),
                    )
                }
                IconButton(onClick = onTtsClick) {
                    Icon(
                        Icons.AutoMirrored.Filled.VolumeUp,
                        contentDescription = stringResource(R.string.reader_tts_play),
                    )
                }
                IconButton(onClick = onSettingsClick) {
                    Icon(
                        Icons.Default.Settings,
                        contentDescription = stringResource(R.string.reader_settings),
                    )
                }
            }
        }
    }
}

@Composable
private fun TocSheetContent(
    toc: List<TocEntry>,
    currentHref: String?,
    onEntryClick: (Int) -> Unit,
) {
    Text(
        stringResource(R.string.reader_toc),
        style = MaterialTheme.typography.titleMedium,
        modifier = Modifier.padding(horizontal = 24.dp, vertical = 8.dp),
    )
    if (toc.isEmpty()) {
        Text(
            stringResource(R.string.reader_no_toc),
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.padding(24.dp),
        )
        return
    }
    LazyColumn(modifier = Modifier.navigationBarsPadding()) {
        itemsIndexed(toc) { index, entry ->
            val current = entry.href.substringBefore('#') == currentHref?.substringBefore('#')
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .background(
                        if (current) MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.35f)
                        else Color.Transparent,
                    )
                    .clickable { onEntryClick(index) }
                    .padding(
                        start = (24 + entry.depth * 20).dp,
                        end = 24.dp,
                        top = 14.dp,
                        bottom = 14.dp,
                    ),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(
                    entry.title.ifBlank { stringResource(R.string.reader_untitled_chapter) },
                    style = if (entry.depth == 0) MaterialTheme.typography.bodyLarge
                    else MaterialTheme.typography.bodyMedium,
                    color = if (current) MaterialTheme.colorScheme.primary
                    else if (entry.depth == 0) MaterialTheme.colorScheme.onSurface
                    else MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f),
                )
                if (current) {
                    Text(
                        stringResource(R.string.reader_reading_here),
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.primary,
                        modifier = Modifier.padding(start = 8.dp),
                    )
                }
            }
        }
    }
}

@Composable
private fun BookmarksSheetContent(
    bookmarks: List<Bookmark>,
    onBookmarkClick: (Bookmark) -> Unit,
    onDeleteClick: (Bookmark) -> Unit,
) {
    Text(
        stringResource(R.string.reader_bookmarks),
        style = MaterialTheme.typography.titleMedium,
        modifier = Modifier.padding(horizontal = 24.dp, vertical = 8.dp),
    )
    if (bookmarks.isEmpty()) {
        Text(
            stringResource(R.string.reader_no_bookmarks),
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.padding(24.dp),
        )
        return
    }
    LazyColumn(modifier = Modifier.navigationBarsPadding()) {
        items(bookmarks, key = { it.id }) { bookmark ->
            ListItem(
                headlineContent = {
                    Text(bookmark.label, maxLines = 1, overflow = TextOverflow.Ellipsis)
                },
                supportingContent = {
                    Text(stringResource(R.string.reader_bookmark_progress, (bookmark.progress * 100).toInt()))
                },
                trailingContent = {
                    IconButton(onClick = { onDeleteClick(bookmark) }) {
                        Icon(Icons.Default.Delete, contentDescription = stringResource(R.string.reader_delete_bookmark))
                    }
                },
                modifier = Modifier.clickable { onBookmarkClick(bookmark) },
            )
        }
    }
}
