package app.parchment.router

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class AppNavigatorTest {
    private val place = Route.Place("node", "1")

    @Test
    fun `content views stack over the map and close straight back to it`() {
        val navigator = AppNavigator()
        navigator.navigate(Route.Library(LibraryKind.Collections))
        navigator.navigate(Route.Collection("c1"))
        assertEquals(2, navigator.contentStack.size)

        navigator.home()
        assertEquals(listOf(Route.Map), navigator.backStack.toList())
        assertTrue(navigator.contentStack.isEmpty())
    }

    @Test
    fun `back lands on the previous content view only when there is one`() {
        val navigator = AppNavigator(place)
        assertEquals(1, navigator.contentStack.size)
        navigator.navigate(Route.Directions())
        assertEquals(listOf(place, Route.Directions()), navigator.contentStack)
        navigator.back()
        assertEquals(listOf(place), navigator.contentStack)
    }

    @Test
    fun `settings opens over the content sheet and closes back to it`() {
        val navigator = AppNavigator(place)
        navigator.navigate(Route.Appearance())
        assertEquals(listOf(Route.Settings, Route.Appearance()), navigator.settingsStack)
        assertEquals(listOf(place), navigator.contentStack)

        navigator.closeSettings()
        assertEquals(listOf(Route.Map, place), navigator.backStack.toList())
    }

    @Test
    fun `a deep settings page opens with its parents beneath it`() {
        val navigator = AppNavigator(Route.RoleDetail("admin"))
        assertEquals(listOf(Route.Settings, Route.Users, Route.Roles, Route.RoleDetail("admin")), navigator.settingsStack)
    }

    @Test
    fun `an open page is returned to rather than repeated`() {
        val navigator = AppNavigator(Route.Account())
        navigator.navigate(Route.Passkeys)
        navigator.navigate(Route.Settings)
        assertEquals(listOf(Route.Settings), navigator.settingsStack)
    }

    @Test
    fun `immersive routes leave the content sheet beneath them`() {
        val navigator = AppNavigator(Route.Directions())
        navigator.navigate(Route.Guidance)
        assertTrue(navigator.contentStack.isEmpty())
        navigator.back()
        assertEquals(listOf(Route.Directions()), navigator.contentStack)
    }

    @Test
    fun `switching library tab replaces the tab`() {
        val navigator = AppNavigator(Route.Library(LibraryKind.Collections))
        navigator.replace(Route.Library(LibraryKind.Trips))
        assertEquals(listOf(Route.Map, Route.Library(LibraryKind.Trips)), navigator.backStack.toList())
    }
}
