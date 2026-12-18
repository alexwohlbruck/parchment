package app.parchment.components.car

import androidx.car.app.model.Action
import androidx.car.app.model.CarText
import androidx.car.app.model.MessageTemplate
import androidx.car.app.navigation.model.MapWithContentTemplate
import app.parchment.R
import org.junit.Assert.assertEquals
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment

@RunWith(RobolectricTestRunner::class)
class CarArrivalTemplateTest {
    private val context = RuntimeEnvironment.getApplication()
    private var tapped = ""

    private fun message(next: Boolean): MessageTemplate {
        val done = Action.Builder().setTitle("Done").setOnClickListener { tapped = "done" }
        val onward = if (next) Action.Builder().setTitle("Continue").setOnClickListener { tapped = "continue" } else null
        val template = arrivalTemplate(CarText.create("Starbucks"), "You have arrived", carIcon(context, R.drawable.ic_location_on),
            done, onward, mapActions(context, true, {}, {}))
        return (template as MapWithContentTemplate).contentTemplate as MessageTemplate
    }

    private fun titles(template: MessageTemplate) = template.actions.map { it.title.toString() }

    private fun primary(template: MessageTemplate) = template.actions.single { it.flags and Action.FLAG_PRIMARY != 0 }.title.toString()

    @Test fun doneIsTheOnlyActionAtTheLastStop() {
        val template = message(next = false)
        assertEquals(listOf("Done"), titles(template))
        assertEquals("Done", primary(template))
    }

    @Test fun continueLeadsWithDoneBesideItWhenAStopFollows() {
        val template = message(next = true)
        assertEquals(listOf("Continue", "Done"), titles(template))
        assertEquals("Continue", primary(template))
    }

    @Test fun doneEndsGuidance() {
        message(next = false).actions.single().onClickDelegate!!.sendClick(object : androidx.car.app.OnDoneCallback {})
        assertEquals("done", tapped)
    }
}
