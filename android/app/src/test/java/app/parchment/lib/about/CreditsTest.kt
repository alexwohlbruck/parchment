package app.parchment.lib.about

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

class CreditsTest {
    private val poweredBy = listOf(CreditLink("© OpenStreetMap", "https://www.openstreetmap.org/copyright"))

    @Test
    fun listsTheSharedGroupsAndOnlyThisAppsOwn() {
        val credits = File("../../web/src/lib/about/credits").let {
            Credits.parse(it.resolve("links.json").readText(), it.resolve("contributors.json").readText(), it.resolve("open-source.json").readText())
        }
        assertTrue(credits.openSource.all { it.platforms == null || it.platforms == listOf("android") })
        assertTrue(credits.openSource.any { it.platforms == listOf("android") })
        assertTrue(credits.openSource.any { it.name == null })
    }

    @Test
    fun countsASharedProjectOnce() {
        val shared = OpenSourceProject("Bun", "https://bun.sh")
        assertEquals(1, Credits.projectCount(listOf(OpenSourceGroup("A", null, listOf(shared)), OpenSourceGroup("B", null, listOf(shared)))))
    }

    @Test
    fun mapDataDropsPoweredByAndRepeats() {
        val osm = MapAttribution("© OpenStreetMap contributors", "https://www.openstreetmap.org/copyright")
        val tiler = MapAttribution("© MapTiler", "https://www.maptiler.com")
        assertEquals(listOf(tiler), Credits.mapData(listOf(osm, tiler, tiler), poweredBy))
    }

    @Test
    fun parsesLinksAndPlainTextFromAttributionHtml() {
        val html = """<a href="https://www.maptiler.com/copyright/">&copy; MapTiler</a> | Natural Earth, RESOLVE Ecoregions 2017 (CC BY 4.0)"""
        assertEquals(
            listOf(MapAttribution("© MapTiler", "https://www.maptiler.com/copyright/"), MapAttribution("Natural Earth, RESOLVE Ecoregions 2017 (CC BY 4.0)", null)),
            Credits.parseAttributionHtml(html),
        )
    }

    @Test
    fun mapAttributionsPutTheMeshCreditsFirst() {
        val sources = listOf("<a href=\"https://www.openstreetmap.org/copyright\">© OpenStreetMap</a>", "© Esri")
        val titles = Credits.mapAttributions(listOf("Google", "Airbus"), sources).map { it.title }
        assertEquals(listOf("Google", "Airbus", "© Esri", "© OpenStreetMap"), titles)
    }
}
