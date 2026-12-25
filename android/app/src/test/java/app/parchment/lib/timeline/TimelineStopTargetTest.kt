package app.parchment.lib.timeline

import app.parchment.types.Bookmark
import app.parchment.types.Coordinates
import app.parchment.types.LocationHistoryStop
import org.junit.Assert.assertEquals
import org.junit.Test

class TimelineStopTargetTest {
    private val home = Bookmark(id = "bm-home", externalIds = mapOf("osm" to "way/42"), name = "Home")
    private val bare = Bookmark(id = "bm-bare")
    private val saved = listOf(home, bare).associateBy { it.id }
    private val point = Coordinates(1.0, 2.0)

    private fun stay(bookmarkId: String?) =
        LocationHistoryStop(id = "s", coordinate = point, startTime = "t", endTime = "t", duration = 60.0, bookmarkId = bookmarkId)

    @Test fun opensTheSavedPlaceAStayWasAt() {
        assertEquals(TimelineStopTarget.SavedPlace(home), TimelineStopTarget.of(stay("bm-home"), saved::get))
    }

    @Test fun centresTheMapOnAnyOtherStay() {
        assertEquals(TimelineStopTarget.Point(point), TimelineStopTarget.of(stay(null), saved::get))
    }

    @Test fun centresTheMapWhenTheSavedPlaceIsGoneOrCannotOpen() {
        assertEquals(TimelineStopTarget.Point(point), TimelineStopTarget.of(stay("bm-gone"), saved::get))
        assertEquals(TimelineStopTarget.Point(point), TimelineStopTarget.of(stay("bm-bare"), saved::get))
    }
}
