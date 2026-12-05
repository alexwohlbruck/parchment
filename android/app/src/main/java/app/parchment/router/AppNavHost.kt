package app.parchment.router

import androidx.compose.animation.AnimatedContentTransitionScope.SlideDirection
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.navigation.NavGraphBuilder
import androidx.navigation.NavHostController
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.rememberNavController
import app.parchment.components.map.MapCanvasState
import app.parchment.views.map.MapScreen
import app.parchment.views.settings.SettingsScreen
import app.parchment.views.settings.pages.AppearancePage
import app.parchment.views.settings.pages.PasskeysPage

/** Routes render over the map, which stays alive beneath them like the web's kept-alive `Map` view. */
@Composable
fun AppNavHost(mapCanvasState: MapCanvasState, launch: LaunchOptions) {
    val navController = rememberNavController()
    val navigate: (AppRoute) -> Unit = { navController.push(it) }
    val back: () -> Unit = { navController.popBackStack() }

    LaunchedEffect(Unit) { launch.route?.let(navController::push) }

    NavHost(
        navController = navController,
        startDestination = AppRoute.MAP.id,
        enterTransition = { slideIntoContainer(SlideDirection.Start, initialOffset = { it / 6 }) + fadeIn() },
        exitTransition = { fadeOut() },
        popEnterTransition = { fadeIn() },
        popExitTransition = { slideOutOfContainer(SlideDirection.End, targetOffset = { it / 6 }) + fadeOut() },
    ) {
        route(AppRoute.MAP) { MapScreen(mapCanvasState, launch.sheet, navigate, launch.accountMenu) }
        route(AppRoute.SETTINGS) { SettingsScreen(navigate, back) }
        route(AppRoute.APPEARANCE) { AppearancePage(back) }
        route(AppRoute.PASSKEYS) { PasskeysPage(back) }
    }
}

/** Settings pages stack on Settings, so back from one lands there as on the web. */
private fun NavHostController.push(route: AppRoute) {
    if (route.isSettingsPage && currentDestination?.route != AppRoute.SETTINGS.id) {
        navigate(AppRoute.SETTINGS.id) { launchSingleTop = true }
    }
    navigate(route.id) { launchSingleTop = true }
}

private fun NavGraphBuilder.route(route: AppRoute, content: @Composable () -> Unit) =
    composable(route.id) { content() }
