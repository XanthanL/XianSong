package com.inkpage.reader.ui.navigation

import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.runtime.Composable
import androidx.navigation.NavType
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.rememberNavController
import androidx.navigation.navArgument
import com.inkpage.reader.ui.library.LibraryScreen
import com.inkpage.reader.ui.reader.ReaderScreen
import com.inkpage.reader.ui.settings.SettingsScreen
import com.inkpage.reader.ui.theme.Motion
import com.inkpage.reader.ui.theme.motionDuration
import com.inkpage.reader.ui.theme.rememberMotionScale

@Composable
fun InkPageNavGraph() {
    val navController = rememberNavController()
    val scale = rememberMotionScale()
    val enterMs = motionDuration(Motion.ENTER_MS, scale)
    val exitMs = motionDuration(Motion.EXIT_MS, scale)
    // 位移缩到原来的 1/3：保留方向感，但不再有“整页被推走”的用力感
    val travel = { width: Int -> (width / 12 * scale).toInt() }

    NavHost(
        navController = navController,
        startDestination = Destinations.LIBRARY,
        // 前进：新页从右侧轻推入；返回：当前页退回右侧，底层页淡入
        enterTransition = {
            fadeIn(tween(enterMs, easing = Motion.EaseOut)) +
                slideInHorizontally(tween(enterMs, easing = Motion.EaseOut)) { travel(it) }
        },
        exitTransition = {
            fadeOut(tween(exitMs, easing = Motion.EaseOut)) +
                slideOutHorizontally(tween(exitMs, easing = Motion.EaseOut)) { -travel(it) / 2 }
        },
        popEnterTransition = {
            fadeIn(tween(enterMs, easing = Motion.EaseOut)) +
                slideInHorizontally(tween(enterMs, easing = Motion.EaseOut)) { -travel(it) / 2 }
        },
        popExitTransition = {
            fadeOut(tween(exitMs, easing = Motion.EaseOut)) +
                slideOutHorizontally(tween(exitMs, easing = Motion.EaseOut)) { travel(it) }
        },
    ) {
        composable(Destinations.LIBRARY) {
            LibraryScreen(
                onOpenBook = { bookId -> navController.navigate(Destinations.reader(bookId)) },
                onOpenSettings = { navController.navigate(Destinations.SETTINGS) },
            )
        }

        composable(Destinations.SETTINGS) {
            SettingsScreen(onBack = { navController.popBackStack() })
        }

        composable(
            route = Destinations.READER_ROUTE,
            arguments = listOf(
                navArgument(Destinations.READER_ARG_BOOK_ID) { type = NavType.LongType },
            ),
        ) {
            ReaderScreen(onBack = { navController.popBackStack() })
        }
    }
}
