package app.parchment.lib.layout

import app.parchment.router.LibraryKind
import app.parchment.router.Route
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class DesktopShellTest {
    private val mouse = InputEnvironment(finePointer = true)
    private val laptop = InputEnvironment(pc = true)

    @Test fun anExpandedWindowWithAnyDesktopSignalGetsTheSidebar() {
        listOf(mouse, laptop, InputEnvironment(chromeOs = true), InputEnvironment(desktopWindow = true)).forEach {
            assertEquals(LayoutMode.Desktop, screenLayout(1280f, 800f, input = it).mode)
        }
        assertEquals(LayoutMode.Desktop, screenLayout(840f, 600f, input = mouse).mode)
    }

    @Test fun touchTabletsKeepTheFloatingCard() {
        assertEquals(LayoutMode.Expanded, screenLayout(1280f, 800f).mode)
        assertEquals(LayoutMode.Medium, screenLayout(800f, 1280f).mode)
    }

    @Test fun aPointerAloneNeverChangesPhonesOrMediumWindows() {
        assertEquals(LayoutMode.Phone, screenLayout(412f, 915f, input = laptop).mode)
        assertEquals(LayoutMode.Medium, screenLayout(839f, 800f, input = laptop).mode)
        assertEquals(LayoutMode.Landscape, screenLayout(915f, 412f, input = mouse).mode)
        assertEquals(LayoutMode.Cover, screenLayout(260f, 300f, input = mouse).mode)
    }

    @Test fun foldPosturesWinOverThePointer() {
        val book = Hinge(640f, 0f, 640f, 800f, vertical = true, separating = true)
        assertEquals(LayoutMode.Expanded, screenLayout(1280f, 800f, listOf(book), input = mouse).mode)
        val flat = Hinge(0f, 400f, 1280f, 400f, vertical = false, separating = true)
        assertEquals(LayoutMode.Tabletop, screenLayout(1280f, 800f, listOf(flat), input = mouse).mode)
    }

    @Test fun desktopIsWideAndFloatsTheMapSheets() {
        assertTrue(LayoutMode.Desktop.wide)
        assertTrue(LayoutMode.Desktop.floating)
    }

    @Test fun debugLaunchCanForceEitherShell() {
        assertTrue(InputEnvironment.forced("desktop")!!.desktop)
        assertFalse(InputEnvironment.forced("touch")!!.desktop)
        assertNull(InputEnvironment.forced(null))
    }

    @Test fun navigationStartsAsTheDrawerFromTheLargeWindowClass() {
        assertFalse(sidebarExpandedByDefault(1599f))
        assertTrue(sidebarExpandedByDefault(1600f))
    }

    @Test fun selectionFollowsTheOpenViewsModule() {
        assertEquals(SidebarDestination.Dashboard, sidebarDestination(emptyList()))
        assertEquals(SidebarDestination.Search, sidebarDestination(listOf(Route.SearchResults(query = "cafe"))))
        assertEquals(SidebarDestination.Directions, sidebarDestination(listOf(Route.Directions(), Route.Trip("1"))))
        assertEquals(SidebarDestination.Library, sidebarDestination(listOf(Route.Library(LibraryKind.Routes), Route.RouteDetail("r"))))
        assertEquals(SidebarDestination.Lookout, sidebarDestination(listOf(Route.Lookout, Route.FriendDetail("ada"))))
        assertEquals(SidebarDestination.OfflineMaps, sidebarDestination(listOf(Route.OfflineMapsEdit("a"))))
        assertNull(sidebarDestination(listOf(Route.Place("node", "1"))))
    }

    @Test fun eachDestinationOpensItsPage() {
        val ask = Route.Ask()
        assertNull(sidebarRoute(SidebarDestination.Search, ask))
        assertNull(sidebarRoute(SidebarDestination.Dashboard, ask))
        assertEquals(Route.Library(LibraryKind.Collections), sidebarRoute(SidebarDestination.Library, ask))
        assertEquals(ask, sidebarRoute(SidebarDestination.Ask, ask))
        assertEquals(Route.Settings, sidebarRoute(SidebarDestination.Settings, ask))
    }
}
