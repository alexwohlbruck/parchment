package app.parchment.lib.router

import app.parchment.lib.library.PublicLinkKind
import app.parchment.lib.library.publicLinkUrl
import app.parchment.router.Route
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class PublicLinkTest {
    private val production = "https://api.parchment.app"
    private val development = "http://10.0.2.2:5000"

    @Test
    fun claimsCollectionRouteAndCanvasLinksOnProduction() {
        assertEquals(PublicLinkTarget(Route.CollectionPublic("tok_1"), production), publicLinkTarget("https://map.parchment.app/shared/tok_1", development))
        assertEquals(PublicLinkTarget(Route.RoutePublic("tok-2"), production), publicLinkTarget("https://map.parchment.app/r/tok-2?utm=x", development))
        assertEquals(PublicLinkTarget(Route.CanvasPublic("tok-3"), production), publicLinkTarget("https://map.parchment.app/c/tok-3", development))
    }

    @Test
    fun claimsTheSelectedServersOwnOriginOnly() {
        assertEquals(development, publicLinkTarget("http://10.0.2.2:5173/shared/t", development)?.server)
        assertNull(publicLinkTarget("http://10.0.2.2:5173/shared/t", production))
        assertNull(publicLinkTarget("https://self.example/shared/t", production))
    }

    @Test
    fun leavesOtherPagesToTheBrowser() {
        assertNull(publicLinkTarget("https://map.parchment.app/library", production))
        assertNull(publicLinkTarget("not a url", production))
    }

    @Test
    fun buildsLinksOnTheServersWebOrigin() {
        assertEquals("https://map.parchment.app/shared/abc", publicLinkUrl(production, PublicLinkKind.Collection, "abc"))
        assertEquals("https://map.parchment.app/r/abc", publicLinkUrl("https://self.example", PublicLinkKind.Route, "abc"))
        assertEquals("http://10.0.2.2:5173/c/abc", publicLinkUrl(development, PublicLinkKind.Canvas, "abc"))
    }
}
