package app.parchment.lib.layout

import app.parchment.router.AppRoute
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class RailDestinationTest {
    @Test fun followsTheOpenModule() {
        assertEquals(RailDestination.Directions, railDestinationOf(AppRoute.TRIP))
        assertEquals(RailDestination.Library, railDestinationOf(AppRoute.COLLECTION))
        assertEquals(RailDestination.Lookout, railDestinationOf(AppRoute.FRIEND_DETAIL))
        assertEquals(RailDestination.OfflineMaps, railDestinationOf(AppRoute.OFFLINE_MAPS_NEW))
        assertEquals(RailDestination.Settings, railDestinationOf(AppRoute.APPEARANCE))
    }

    @Test fun selectsNothingOnTheMapOrAPlace() {
        assertNull(railDestinationOf(AppRoute.MAP))
        assertNull(railDestinationOf(AppRoute.PLACE))
    }
}
