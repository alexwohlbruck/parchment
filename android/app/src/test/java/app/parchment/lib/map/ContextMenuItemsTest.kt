package app.parchment.lib.map

import app.parchment.router.Route
import app.parchment.types.Coordinates
import org.junit.Assert.assertEquals
import org.junit.Test

class ContextMenuItemsTest {
    private val point = Coordinates(35.2271, -80.8431)
    private fun sections(spot: ContextSpot = ContextSpot(point), multistop: Boolean = false) = contextMenuSections(spot, multistop)
    private fun copy(spot: ContextSpot) = sections(spot)[2].filterIsInstance<ContextMenuItem.CopyLocation>().single().values

    @Test fun `shows a placeholder while geocoding and the coordinates always`() {
        val head = sections(ContextSpot(point, geocoding = true))[0]
        assertEquals(listOf(ContextMenuItem.Loading, ContextMenuItem.OpenCoords("35.22710, -80.84310", Route.PlaceCoords(35.2271, -80.8431))), head)
    }

    @Test fun `leaves the place row out when geocoding found nothing`() {
        assertEquals(1, sections()[0].size)
    }

    @Test fun `opens the geocoded route, else a named location, else the coordinates`() {
        val node = Route.Place("node", "1")
        assertEquals(node, (sections(ContextSpot(point, name = "Cafe", route = node))[0][0] as ContextMenuItem.OpenPlace).route)
        assertEquals(Route.PlaceLocation("Cafe", 35.2271, -80.8431), (sections(ContextSpot(point, name = "Cafe"))[0][0] as ContextMenuItem.OpenPlace).route)
        val addressOnly = sections(ContextSpot(point, address = "1 Main St"))[0][0] as ContextMenuItem.OpenPlace
        assertEquals("1 Main St", addressOnly.label)
        assertEquals(Route.PlaceCoords(35.2271, -80.8431), addressOnly.route)
    }

    @Test fun `swaps the directions items for Add stop when multistop`() {
        assertEquals(listOf(ContextMenuItem.DirectionsFrom, ContextMenuItem.DirectionsTo, ContextMenuItem.AddNote, ContextMenuItem.Measure(false)), sections()[1])
        assertEquals(listOf(ContextMenuItem.AddStop, ContextMenuItem.AddNote, ContextMenuItem.Measure(false)), sections(multistop = true)[1])
        assertEquals(ContextMenuItem.Measure(true), contextMenuSections(ContextSpot(point), false, measuring = true)[1].last())
    }

    @Test fun `copies readable values first, coordinates at full precision`() {
        val values = copy(ContextSpot(Coordinates(35.227123456, -80.8431), name = "Cafe", address = "1 Main St", words = "a.b.c"))
        assertEquals(listOf("Cafe", "1 Main St", "35.22712, -80.84310", values[3].label, "///a.b.c"), values.map { it.label })
        assertEquals("35.227123456, -80.8431", values[2].value)
        assertEquals("///a.b.c", values[4].value)
        assertEquals(listOf("messages.placeNameCopied", "messages.addressCopied", "messages.coordinatesCopied", "messages.plusCodeCopied", "messages.what3wordsCopied"), values.map { it.message })
    }

    @Test fun `skips an address equal to the name and missing words`() {
        val values = copy(ContextSpot(point, name = "Main St", address = "Main St"))
        assertEquals(listOf("messages.placeNameCopied", "messages.coordinatesCopied", "messages.plusCodeCopied"), values.map { it.message })
    }

    @Test fun `offers every map service and only the editors a phone can open`() {
        val rest = sections()[2]
        assertEquals(ExternalMapService.entries, (rest[1] as ContextMenuItem.ViewIn).services)
        assertEquals(listOf(MapEditor.Id, MapEditor.Rapid), (rest[2] as ContextMenuItem.EditMap).editors)
    }
}
