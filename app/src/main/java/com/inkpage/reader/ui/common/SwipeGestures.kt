package com.inkpage.reader.ui.common

import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.ui.Modifier
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp

/**
 * 页面级横滑导航手势：累计一次手势内的水平位移，松手时超过阈值才触发，
 * 避免与列表纵向滚动、滑杆等子组件的手势冲突（子组件消费掉的事件不会传到这里）。
 *
 * @param onSwipeRight 向右滑动超过阈值时回调（如 首页 → 设置页）
 * @param onSwipeLeft 向左滑动超过阈值时回调（如 设置页 → 返回首页）
 * @param threshold 触发阈值，默认 140dp，保证是“较大幅度”的滑动
 */
fun Modifier.swipeToNavigate(
    onSwipeRight: (() -> Unit)? = null,
    onSwipeLeft: (() -> Unit)? = null,
    threshold: Dp = 140.dp,
): Modifier = pointerInput(onSwipeRight, onSwipeLeft) {
    val thresholdPx = threshold.toPx()
    var dragTotal = 0f
    detectHorizontalDragGestures(
        onDragStart = { dragTotal = 0f },
        onDragCancel = { dragTotal = 0f },
        onDragEnd = {
            when {
                dragTotal > thresholdPx -> onSwipeRight?.invoke()
                dragTotal < -thresholdPx -> onSwipeLeft?.invoke()
            }
            dragTotal = 0f
        },
    ) { _, dragAmount ->
        dragTotal += dragAmount
    }
}
