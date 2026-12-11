package app.parchment.router

import androidx.compose.runtime.Stable
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.saveable.listSaver
import app.parchment.lib.router.RoutePath
import androidx.compose.runtime.staticCompositionLocalOf

/**
 * The app's history, like the browser's under vue-router: a stack of routes over the map.
 * Content views stack in the content sheet and Settings pages stack in its dialog, each
 * over whatever was open beneath them.
 */
@Stable
class AppNavigator(initial: Route? = null) {
    val backStack = mutableStateListOf<Route>(Route.Map)

    init {
        initial?.let(::navigate)
    }

    val current: Route get() = backStack.last()

    /** True while a back gesture previews the route beneath the top one, so the map shows what back will reveal. */
    var previewingBack: () -> Boolean = { false }

    /** The stack as drawn: during a back preview, without its top route. */
    private val visibleStack: List<Route> get() = if (previewingBack() && backStack.size > 1) backStack.dropLast(1) else backStack

    /** Settings pages on top of the stack, root first. */
    val settingsStack: List<Route> get() = backStack.takeLastWhile { it.container == RouteContainer.SettingsDialog }

    /** Content views directly beneath Settings (or on top), oldest first. Empty when the sheet is closed. */
    val contentStack: List<Route>
        get() = visibleStack.dropLastWhile { it.container == RouteContainer.SettingsDialog }
            .takeLastWhile { it.container == RouteContainer.ContentSheet }

    /** The container showing beneath any Settings dialog. */
    val baseContainer: RouteContainer
        get() = visibleStack.lastOrNull { it.container != RouteContainer.SettingsDialog }?.container ?: RouteContainer.Dashboard

    fun navigate(route: Route) {
        when {
            route == Route.Map || route == Route.Signin -> return home()
            route in openStack -> return popTo(route)
            route.container == RouteContainer.SettingsDialog -> settingsParents(route).forEach { if (it !in settingsStack) backStack.add(it) }
        }
        backStack.add(route)
    }

    /** Swaps the top route without adding history, as between the library's tabs. */
    fun replace(route: Route) {
        if (route in openStack) popTo(route) else backStack[backStack.lastIndex] = route
    }

    fun back() {
        if (backStack.size > 1) backStack.removeAt(backStack.lastIndex)
    }

    /** The content sheet's close button: straight back to the map, like the web's `handleHome`. */
    fun home() {
        backStack.retainAll { it == Route.Map }
    }

    fun closeSettings() {
        repeat(settingsStack.size) { backStack.removeAt(backStack.lastIndex) }
    }

    /** The stack a new route would join; a route already in it is popped back to, never repeated. */
    private val openStack: List<Route>
        get() = settingsStack.ifEmpty { backStack.takeLastWhile { it.container == RouteContainer.ContentSheet } }

    private fun popTo(route: Route) {
        while (current != route) back()
    }

    companion object {
        /** Keeps the history through activity recreation (dark mode, language), as the web's survives a reload. */
        val Saver = listSaver<AppNavigator, String>(
            save = { navigator -> navigator.backStack.map(RoutePath::format) },
            restore = { paths -> AppNavigator().apply { backStack.addAll(paths.drop(1).map { RoutePath.parse(it) }) } },
        )
    }

    /** Pages a Settings page opens from, so back from a deep link walks up the tree. */
    private fun settingsParents(route: Route): List<Route> = when (route) {
        Route.Settings -> emptyList()
        Route.Passkeys, Route.Sessions -> listOf(Route.Settings, Route.Account())
        Route.SatelliteImagery -> listOf(Route.Settings, Route.Appearance())
        is Route.UserDetail -> listOf(Route.Settings, Route.Users)
        is Route.RoleDetail -> listOf(Route.Settings, Route.Users, Route.Roles)
        is Route.PermissionDetail -> listOf(Route.Settings, Route.Users, Route.Permissions)
        Route.Roles, Route.Permissions -> listOf(Route.Settings, Route.Users)
        else -> listOf(Route.Settings)
    }
}

val LocalAppNavigator = staticCompositionLocalOf<AppNavigator> {
    error("AppNavigator is provided by the shell")
}
