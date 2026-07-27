package com.inkpage.reader.ui.navigation

import androidx.compose.animation.core.FastOutSlowInEasing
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

@Composable
fun InkPageNavGraph() {
    val navController = rememberNavController()

    NavHost(
        navController = navController,
        startDestination = Destinations.LIBRARY,
        // 前进：新页从右侧滑入；返回：当前页滑回右侧，底层页淡入
        enterTransition = {
            slideInHorizontally(tween(320, easing = FastOutSlowInEasing)) { it / 4 } +
                fadeIn(tween(320))
        },
        exitTransition = {
            slideOutHorizontally(tween(320, easing = FastOutSlowInEasing)) { -it / 6 } +
                fadeOut(tween(200))
        },
        popEnterTransition = {
            slideInHorizontally(tween(320, easing = FastOutSlowInEasing)) { -it / 6 } +
                fadeIn(tween(320))
        },
        popExitTransition = {
            slideOutHorizontally(tween(320, easing = FastOutSlowInEasing)) { it / 4 } +
                fadeOut(tween(200))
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
