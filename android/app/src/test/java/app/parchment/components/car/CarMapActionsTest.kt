package app.parchment.components.car

import androidx.car.app.navigation.model.MapController
import androidx.car.app.navigation.model.NavigationTemplate
import org.junit.Assert.assertEquals
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment

@RunWith(RobolectricTestRunner::class)
class CarMapActionsTest {
    private val context = RuntimeEnvironment.getApplication()

    private fun strip(following: Boolean) = mapActions(context, following, {}, {})

    @Test fun mapTemplatesAcceptTheStripWhileFollowingOrNot() {
        listOf(true, false).forEach { following ->
            MapController.Builder().setMapActionStrip(strip(following)).build()
            NavigationTemplate.Builder().setActionStrip(androidx.car.app.model.ActionStrip.Builder()
                .addAction(androidx.car.app.model.Action.BACK).build()).setMapActionStrip(strip(following)).build()
        }
    }

    @Test fun recenterAppearsOnlyAfterTheMapIsMoved() {
        assertEquals(3, strip(following = true).actions.size)
        assertEquals(4, strip(following = false).actions.size)
    }

    @Test fun guidanceOffersTheOverviewUntilTheMapIsMovedThenRecenter() {
        assertEquals(4, mapActions(context, following = true, recenter = {}, zoom = {}, overview = {}).actions.size)
        assertEquals(4, mapActions(context, following = false, recenter = {}, zoom = {}, overview = {}).actions.size)
    }
}
