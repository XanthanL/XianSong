package com.inkpage.reader.ui.reader

import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Pause
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.SkipNext
import androidx.compose.material.icons.filled.SkipPrevious
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.inkpage.reader.R
import com.inkpage.reader.tts.TtsState
import com.inkpage.reader.ui.components.GlassSurface
import com.inkpage.reader.ui.theme.Motion
import com.inkpage.reader.ui.theme.motionDuration
import com.inkpage.reader.ui.theme.rememberMotionScale

/**
 * 朗读播放条：当前句预览 + 发丝进度 + 播放控制。
 * 悬浮于阅读器底部，朗读激活期间常驻；不做图标切换动画，
 * 播放/暂停是高频动作，立即响应比“好看的过渡”更重要。
 */
@Composable
fun TtsPlaybackBar(
    state: TtsState,
    speed: Float,
    onSpeedChange: (Float) -> Unit,
    onPlayPause: () -> Unit,
    onPrevious: () -> Unit,
    onNext: () -> Unit,
    onStop: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val motionScale = rememberMotionScale()
    val targetProgress = if (state.totalSentences == 0) {
        0f
    } else {
        (state.currentIndex.toFloat() / state.totalSentences).coerceIn(0f, 1f)
    }
    val progress by animateFloatAsState(
        targetValue = targetProgress,
        animationSpec = tween(
            durationMillis = motionDuration(Motion.PROGRESS_MS, motionScale),
            easing = LinearEasing,
        ),
        label = "ttsProgress",
    )

    GlassSurface(
        modifier = modifier.fillMaxWidth(),
        shape = RoundedCornerShape(topStart = 12.dp, topEnd = 12.dp),
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .navigationBarsPadding()
                .padding(horizontal = 16.dp, vertical = 8.dp),
        ) {
            Text(
                state.currentSentence.ifBlank { "…" },
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
            )

            LinearProgressIndicator(
                progress = { progress },
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(vertical = 8.dp)
                    .height(2.dp),
            )

            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.Center,
            ) {
                IconButton(onClick = onPrevious) {
                    Icon(Icons.Default.SkipPrevious, contentDescription = stringResource(R.string.tts_prev))
                }
                IconButton(onClick = onPlayPause) {
                    Icon(
                        if (state.playing) Icons.Default.Pause else Icons.Default.PlayArrow,
                        contentDescription = if (state.playing) {
                            stringResource(R.string.tts_pause)
                        } else {
                            stringResource(R.string.tts_play_action)
                        },
                        tint = MaterialTheme.colorScheme.primary,
                    )
                }
                IconButton(onClick = onNext) {
                    Icon(Icons.Default.SkipNext, contentDescription = stringResource(R.string.tts_next))
                }
                IconButton(onClick = onStop) {
                    Icon(Icons.Default.Close, contentDescription = stringResource(R.string.tts_stop))
                }
                // 倍速快捷键：成熟听书产品的标配；循环到头回到最低档，
                // 写回全局偏好后设置页与下次朗读同步生效
                TextButton(
                    onClick = {
                        val options = floatArrayOf(0.75f, 1f, 1.25f, 1.5f, 2f)
                        onSpeedChange(options.firstOrNull { it > speed + 0.01f } ?: options.first())
                    },
                    modifier = Modifier.padding(start = 4.dp),
                ) {
                    Text(
                        "%.2fx".format(speed),
                        style = MaterialTheme.typography.labelLarge,
                    )
                }
            }
        }
    }
}
