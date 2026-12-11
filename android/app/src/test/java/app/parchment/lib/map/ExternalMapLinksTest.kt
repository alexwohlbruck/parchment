package app.parchment.lib.map

import app.parchment.types.Coordinates
import java.net.URI
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/** The web's `external-map-links.test.ts` cases. */
class ExternalMapLinksTest {
    private val nyc = Coordinates(40.7128, -74.006)

    @Test fun `every service gives an absolute URL carrying both coordinates`() {
        for (service in ExternalMapService.entries) {
            val url = externalMapUrl(service, nyc, 14.6)
            URI(url)
            assertTrue(url, url.startsWith("https://"))
            assertTrue(url, "40.7128" in url && "-74.006" in url)
        }
    }

    @Test fun `orders coordinates per each service's own convention`() {
        assertTrue("@40.7128,-74.006" in externalMapUrl(ExternalMapService.Google, nyc, 14.0))
        assertTrue("/40.7128/-74.006" in externalMapUrl(ExternalMapService.Osm, nyc, 14.0))
        assertTrue("ll=-74.006%2C40.7128" in externalMapUrl(ExternalMapService.Yandex, nyc, 14.0))
        assertTrue("m=-74.006%2C40.7128" in externalMapUrl(ExternalMapService.TwoGis, nyc, 14.0))
        assertTrue("ll=40.7128,-74.006" in externalMapUrl(ExternalMapService.Apple, nyc, 14.0))
    }

    @Test fun `rounds zoom up only where the service takes an integer`() {
        assertTrue("map=15/" in externalMapUrl(ExternalMapService.Osm, nyc, 14.2))
        assertTrue("z=15" in externalMapUrl(ExternalMapService.Yandex, nyc, 14.2))
        assertTrue(",14.2z" in externalMapUrl(ExternalMapService.Google, nyc, 14.2))
        assertTrue(",14z" in externalMapUrl(ExternalMapService.Google, nyc, 14.0))
    }

    @Test fun `editors give URLs with both coordinates`() {
        for (editor in MapEditor.entries) {
            val url = mapEditorUrl(editor, nyc)
            URI(url)
            assertTrue(url, "40.7128" in url && "-74.006" in url)
        }
        assertTrue("127.0.0.1:8111" in mapEditorUrl(MapEditor.Josm, nyc))
    }

    @Test fun `opens the web editors at building-level zoom`() {
        assertTrue("map=18/" in mapEditorUrl(MapEditor.Id, nyc))
        assertTrue("map=18/" in mapEditorUrl(MapEditor.Rapid, nyc))
    }

    @Test fun `prints numbers as JavaScript does`() {
        assertEquals("0.00001", jsNumber(0.00001))
        assertEquals("14", jsNumber(14.0))
        assertEquals("-80.8431", jsNumber(-80.8431))
    }
}
