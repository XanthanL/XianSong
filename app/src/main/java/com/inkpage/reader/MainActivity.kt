package com.inkpage.reader

import android.content.Context
import android.os.Bundle
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.viewModels
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.graphicsLayer
import androidx.fragment.app.FragmentActivity
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.inkpage.reader.ui.navigation.InkPageNavGraph
import com.inkpage.reader.ui.theme.InkPageTheme
import com.inkpage.reader.ui.theme.Motion
import com.inkpage.reader.ui.theme.motionDuration
import com.inkpage.reader.ui.theme.rememberMotionScale
import com.inkpage.reader.ui.theme.ThemeViewModel
import com.inkpage.reader.util.AppLanguage
import dagger.hilt.android.AndroidEntryPoint

/**
 * 单 Activity 宿主。
 *
 * 继承 [FragmentActivity]（而非仅 ComponentActivity），因为 Readium 的
 * EpubNavigatorFragment 需要 FragmentManager 支持，阅读器页面通过
 * Fragment 与 Compose 互操作嵌入。
 */
@AndroidEntryPoint
class MainActivity : FragmentActivity() {

    private val themeViewModel: ThemeViewModel by viewModels()

    override fun attachBaseContext(newBase: Context) {
        // 应用界面语言偏好（跟随系统 / 中文 / English）
        super.attachBaseContext(AppLanguage.wrap(newBase))
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        // 进程被杀后恢复时，Readium 导航器 Fragment 的自定义 FragmentFactory 已丢失，
        // 直接恢复会崩溃；剥离 Fragment 状态，由 Compose 端按当前路由重建阅读器。
        savedInstanceState?.remove("android:support:fragments")
        savedInstanceState?.remove("android:fragments")
        enableEdgeToEdge()
        super.onCreate(savedInstanceState)
        setContent {
            val readerTheme by themeViewModel.readerTheme.collectAsStateWithLifecycle()
            // 启动只做一次短淡入；缩放会放大冷启动的抖动感，极简版直接去掉
            var appeared by remember { mutableStateOf(false) }
            LaunchedEffect(Unit) { appeared = true }
            val motionScale = rememberMotionScale()
            val launchAlpha by animateFloatAsState(
                targetValue = if (appeared) 1f else 0f,
                animationSpec = tween(
                    durationMillis = motionDuration(Motion.LAUNCH_MS, motionScale),
                    easing = Motion.EaseOut,
                ),
                label = "launchFade",
            )
            InkPageTheme(readerTheme = readerTheme) {
                Surface(
                    modifier = Modifier.fillMaxSize(),
                    color = MaterialTheme.colorScheme.background,
                ) {
                    Box(
                        Modifier
                            .fillMaxSize()
                            .graphicsLayer { alpha = launchAlpha },
                    ) {
                        InkPageNavGraph()
                    }
                }
            }
        }
    }
}
