package app.parchment.lib.settings

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class SettingsIndexTest {
    private val index = SettingsIndex.parse(
        """
        [
          { "pageId": "account", "sections": [
            { "id": "user", "titleKey": "settings.account.user.title", "keywords": ["name", "avatar"] },
            { "id": "subscription", "titleKey": "settings.billing.title" },
            { "id": "identity", "titleKey": "friends.identity.title" },
            { "id": "sessions", "titleKey": "settings.account.sessions.title", "keywords": ["devices"] },
            { "id": "passkeys", "titleKey": "settings.account.passkeys.title", "keywords": ["webauthn"] }
          ] },
          { "pageId": "behavior", "sections": [
            { "id": "units", "titleKey": "settings.behavior.units.title", "keywords": ["metric", "imperial"] }
          ] },
          { "pageId": "navigation", "sections": [
            { "id": "location-marker", "titleKey": "guidance.vehicle.title", "keywords": ["puck"] }
          ] },
          { "pageId": "appearance", "sections": [
            { "id": "app-theme", "titleKey": "settings.appearance.appTheme.title", "items": [
              { "titleKey": "settings.appearance.appTheme.radius.title" },
              { "titleKey": "settings.appearance.appTheme.color.title" }
            ] },
            { "id": "configuration", "titleKey": "settings.mapSettings.configuration.title", "items": [
              { "titleKey": "settings.mapSettings.configuration.3dObjects" },
              { "titleKey": "settings.mapSettings.configuration.3dTerrain" },
              { "titleKey": "settings.mapSettings.configuration.indoorMaps", "descriptionKey": "settings.mapSettings.configuration.indoorMapsDescription" }
            ] }
          ] },
          { "pageId": "users", "admin": true, "permissions": { "any": ["users:read", "roles:read"] }, "sections": [
            { "id": "roles", "titleKey": "settings.users.roles.title" }
          ] },
          { "pageId": "integrations", "permissions": "integrations:read:user", "sections": [
            { "id": "integrations", "titleKey": "settings.integrations.title" }
          ] }
        ]
        """,
    )

    private val strings = mapOf(
        "settings.account.title" to "Account",
        "settings.behavior.title" to "Behavior",
        "settings.navigation.title" to "Navigation",
        "settings.appearance.title" to "Appearance",
        "settings.integrations.title" to "Integrations",
        "settings.account.user.title" to "User",
        "settings.billing.title" to "Subscription",
        "friends.identity.title" to "Federation identity",
        "settings.account.sessions.title" to "Sessions",
        "settings.account.passkeys.title" to "Passkeys",
        "settings.behavior.units.title" to "Units",
        "guidance.vehicle.title" to "Location marker",
        "settings.appearance.appTheme.title" to "App theme",
        "settings.appearance.appTheme.radius.title" to "Radius",
        "settings.appearance.appTheme.color.title" to "Color",
        "settings.mapSettings.configuration.title" to "Map configuration",
        "settings.mapSettings.configuration.3dObjects" to "3D trees and street furniture",
        "settings.mapSettings.configuration.3dTerrain" to "3D terrain",
        "settings.mapSettings.configuration.indoorMaps" to "Indoor maps",
        "settings.mapSettings.configuration.indoorMapsDescription" to "Show floor plans for airports",
        "settings.users.roles.title" to "Roles",
    )

    private val shipped = SHIPPED_SECTIONS + "users.roles"
    private val entries = SettingsIndex.searchEntries(index, granted = emptySet(), translate = strings::get, shipped = shipped)

    private fun titles(query: String, from: List<SettingsSearchEntry> = entries) = SettingsIndex.search(from, query).map { it.title }

    @Test
    fun `an item lands on its section with page and section as its subtitle`() {
        val terrain = SettingsIndex.search(entries, "terrain").first()
        assertEquals("3D terrain", terrain.title)
        assertEquals("appearance" to "configuration", terrain.pageId to terrain.sectionId)
        assertEquals("Appearance · Map configuration", terrain.subtitle)
    }

    @Test
    fun `ranks title prefix, then word prefix, then title substring, then haystack words, then letters in order`() {
        val custom = listOf(
            entry("Fuzzy match", "fuzzy match"),
            entry("Keyword only", "mapping stuff"),
            entry("Bitmap", "bitmap"),
            entry("Road map", "road map"),
            entry("Map style", "map style"),
        )
        assertEquals(listOf("Map style", "Road map", "Bitmap", "Keyword only"), titles("map", custom))
        assertEquals(listOf("Fuzzy match"), titles("fzy", custom))
        assertTrue(titles("mpf", custom).isEmpty())
    }

    @Test
    fun `looks for letters in order within one title word`() {
        val custom = listOf(entry("Road labels", "road labels"), entry("3D terrain", "3d terrain"))
        assertTrue(titles("roles", custom).isEmpty())
        assertEquals(listOf("3D terrain"), titles("trrain", custom))
    }

    @Test
    fun `ignores case and diacritics, and keeps index order on ties`() {
        val custom = listOf(entry("Ubicación", "ubicación"), entry("ubicacion local", "ubicacion local"))
        assertEquals(listOf("Ubicación", "ubicacion local"), titles("UBICACION", custom))
    }

    @Test
    fun `matches keywords`() {
        assertEquals(listOf("Units"), titles("metric"))
        assertEquals("Passkeys", titles("passkey").first())
        assertEquals("Location marker", titles("puck").first())
    }

    @Test
    fun `leaves out sections the app doesn't render and items it omits`() {
        assertTrue(titles("scooter").isEmpty())
        assertTrue(titles("radius").isEmpty())
        assertTrue(titles("subscription").isEmpty())
        assertEquals(listOf("Color"), titles("color"))
    }

    @Test
    fun `leaves out pages the permissions don't allow`() {
        assertTrue(titles("roles").isEmpty())
        val admin = SettingsIndex.searchEntries(index, setOf("roles:read"), strings::get, shipped)
        assertEquals(listOf("Roles"), titles("roles", admin))
    }

    @Test
    fun `stops at twelve results`() {
        val many = (1..20).map { entry("Setting $it", "setting") }
        assertEquals(12, SettingsIndex.search(many, "setting").size)
        assertTrue(SettingsIndex.search(many, "  ").isEmpty())
    }

    @Test
    fun `subtitles a page with its first three sections, skipping billing`() {
        assertEquals("User · Federation identity · Sessions", SettingsIndex.subtitleFor(index[0], strings::get))
        assertEquals("", SettingsIndex.subtitleFor(index.single { it.pageId == "integrations" }, strings::get))
    }

    private fun entry(title: String, haystack: String) = SettingsSearchEntry("p", "s", title, "", haystack)
}
