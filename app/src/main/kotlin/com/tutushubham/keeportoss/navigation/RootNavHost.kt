package com.tutushubham.keeportoss.navigation

import android.net.Uri
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.dropUnlessResumed
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.rememberNavController
import androidx.navigation.navArgument
import com.tutushubham.keeportoss.feature.albums.AlbumsScreen
import com.tutushubham.keeportoss.feature.deck.DeckScreen
import com.tutushubham.keeportoss.feature.deck.VideoPreview
import com.tutushubham.keeportoss.feature.onboarding.OnboardingRoute
import com.tutushubham.keeportoss.feature.review.ReviewScreen
import com.tutushubham.keeportoss.feature.settings.AboutRoute
import com.tutushubham.keeportoss.feature.settings.HelpRoute
import com.tutushubham.keeportoss.feature.settings.SettingsRoute

private object Routes {
    const val ONBOARDING = "onboarding"
    const val ALBUMS = "albums"
    const val SETTINGS = "settings"
    const val HELP = "help?topic={topic}"
    const val ABOUT = "about"
    const val REVIEW = "review?albumId={albumId}"

    /** Every album's marks: the review reads no albumId here. */
    const val REVIEW_ALL = "review-all"
    const val DECK = "deck?albumId={albumId}&title={title}"
}

@Composable
fun RootNavHost(onboardingDone: Boolean) {
    val navController = rememberNavController()
    // Fixed at first composition: finishing onboarding navigates, it does not rebuild the graph.
    val start = remember { if (onboardingDone) Routes.ALBUMS else Routes.ONBOARDING }
    NavHost(navController = navController, startDestination = start) {
        composable(Routes.ONBOARDING) {
            OnboardingRoute(
                onFinished = {
                    navController.navigate(Routes.ALBUMS) {
                        popUpTo(Routes.ONBOARDING) { inclusive = true }
                        launchSingleTop = true
                    }
                },
            )
        }
        composable(Routes.ALBUMS) {
            AlbumsScreen(
                onOpenSettings = dropUnlessResumed { navController.navigate(Routes.SETTINGS) },
                onOpenAlbum = { id, title ->
                    // A second tap while the screen is changing opens nothing.
                    if (navController.currentDestination?.route == Routes.ALBUMS) {
                        navController.navigate("deck?albumId=${Uri.encode(id)}&title=${Uri.encode(title)}")
                    }
                },
                onReviewAll = dropUnlessResumed { navController.navigate(Routes.REVIEW_ALL) },
            )
        }
        composable(
            Routes.DECK,
            // Both may be empty: items in no folder have the album id "".
            arguments = listOf("albumId", "title").map { navArgument(it) { defaultValue = "" } },
        ) { entry ->
            val albumId = entry.arguments?.getString("albumId").orEmpty()
            DeckScreen(
                onBack = dropUnlessResumed { navController.popBackStack() },
                onReview = dropUnlessResumed { navController.navigate("review?albumId=${Uri.encode(albumId)}") },
            )
        }
        composable(Routes.REVIEW, arguments = listOf(navArgument("albumId") { defaultValue = "" })) {
            ReviewScreen(
                onBack = dropUnlessResumed { navController.popBackStack() },
                video = { VideoPreview(it) },
            )
        }
        composable(Routes.REVIEW_ALL) {
            ReviewScreen(
                onBack = dropUnlessResumed { navController.popBackStack() },
                video = { VideoPreview(it) },
            )
        }
        composable(Routes.SETTINGS) {
            SettingsRoute(
                onBack = dropUnlessResumed { navController.popBackStack() },
                onHelp = dropUnlessResumed { navController.navigate("help") },
                onAbout = dropUnlessResumed { navController.navigate(Routes.ABOUT) },
            )
        }
        composable(Routes.HELP, arguments = listOf(navArgument("topic") { nullable = true })) { entry ->
            HelpRoute(
                topicId = entry.arguments?.getString("topic"),
                onOpen = { if (entry.lifecycle.currentState.isAtLeast(Lifecycle.State.RESUMED)) navController.navigate("help?topic=$it") },
                onBack = dropUnlessResumed { navController.popBackStack() },
            )
        }
        composable(Routes.ABOUT) {
            AboutRoute(onBack = dropUnlessResumed { navController.popBackStack() })
        }
    }
}
