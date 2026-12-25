package app.parchment.services.about

import app.parchment.services.osm.OsmAccountService
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class GitHubReleasesServiceTest {
    @Test
    fun whatsNewNamesTheReleaseElseItsTag() {
        val named = """{"tag_name":"v0.29.0","name":"Offline ready","html_url":"https://github.com/a/b/releases/tag/v0.29.0","draft":false}"""
        assertEquals(GitHubReleasesService.Summary("Offline ready", "https://github.com/a/b/releases/tag/v0.29.0"), GitHubReleasesService.summary(named))
        assertEquals("v0.29.0", GitHubReleasesService.summary("""{"tag_name":"v0.29.0","name":"","html_url":"x"}""")?.title)
        assertNull(GitHubReleasesService.summary("{}"))
    }

    @Test
    fun theOsmProfileLinkEncodesTheName() {
        assertEquals("https://www.openstreetmap.org/user/Map%20Maker", OsmAccountService.profileUrl("Map Maker"))
    }
}
