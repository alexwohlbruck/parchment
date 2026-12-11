package app.parchment.wear.lib.directions

import app.parchment.lib.directions.ManeuverKind
import java.time.Instant
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.jsonObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class RoutePlanTest {
    private fun parse(text: String) = parseRoutePlan(Json.parseToJsonElement(text).jsonObject)

    @Test
    fun aWalkKeepsItsInstructionsAsSteps() {
        val plan = parse(
            """{"trips":[{"trip":{"tripStats":{"totalDuration":840,"totalDistance":1100},"latestEndTime":"2026-12-11T14:14:00Z","segments":[
              {"mode":"walking","instructions":[
                {"type":"depart","text":"Head north on 5th Ave","distance":200},
                {"type":"turn","modifier":"left","text":"Turn left onto 42nd St","distance":900},
                {"type":"destination","text":"Arrive at Home","distance":0}]}]}}]}""",
        )!!
        assertEquals(840.0, plan.durationSeconds, 0.0)
        assertEquals(Instant.parse("2026-12-11T14:14:00Z"), plan.arriveAt)
        assertEquals(listOf(ManeuverKind.Straight, ManeuverKind.Left, ManeuverKind.Arrive), plan.steps.map { it.kind })
        assertEquals("Turn left onto 42nd St", plan.steps[1].text)
        assertNull(plan.firstRide)
    }

    @Test
    fun aTransitTripNamesItsLinesAndFirstDeparture() {
        val plan = parse(
            """{"trips":[{"trip":{"tripStats":{"totalDuration":1500},"departureProfile":{"plannedRunIndex":1,"runs":[
                {"leaveBy":"2026-12-11T13:40:00Z"},{"leaveBy":"2026-12-11T13:45:00Z"}]},"segments":[
              {"mode":"walking","instructions":[{"type":"depart","text":"Walk to 7th St","distance":300}]},
              {"mode":"transit","startTime":"2026-12-11T13:51:00Z","distance":4000,"details":{"transitDetails":{
                "route":{"shortName":"B","longName":"Blue","color":"0039A6","type":1},"headsign":"Downtown","departureStop":{"name":"7th St"}}}},
              {"mode":"transit","startTime":"2026-12-11T14:05:00Z","details":{"transitDetails":{"route":{"longName":"Red","color":"#EE352E"}}}}]}}]}""",
        )!!
        assertEquals(listOf("B", "Red"), plan.lines.map { it.name })
        assertEquals("0039A6", plan.lines.first().colour)
        assertEquals("1", plan.lines.first().routeType)
        assertEquals(FirstRide(plan.lines.first(), Instant.parse("2026-12-11T13:51:00Z"), "7th St"), plan.firstRide)
        assertEquals(Instant.parse("2026-12-11T13:45:00Z"), plan.leaveBy)
        assertEquals(ManeuverKind.Board, plan.steps[1].kind)
        assertEquals("B · Downtown", plan.steps[1].text)
    }

    @Test
    fun noTripsIsNoPlan() {
        assertNull(parse("""{"trips":[]}"""))
    }

    @Test
    fun cyclingReadsAsBiking() {
        assertEquals(TravelMode.Biking, TravelMode.of("cycling"))
        assertEquals(TravelMode.Transit, TravelMode.of("transit"))
        assertNull(TravelMode.of("rideshare"))
    }
}
