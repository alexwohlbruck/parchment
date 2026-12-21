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

    private fun drive(seconds: Int, street: String, mode: String = "driving") =
        """{"trip":{"tripStats":{"totalDuration":$seconds},"segments":[{"mode":"$mode","instructions":[
          {"type":"depart","text":"Head north","streetName":"Elm St","distance":200},
          {"type":"turn","modifier":"left","text":"Turn left onto $street","streetName":"$street","distance":4000}]}]}}"""

    @Test
    fun choicesAreUpToThreeTripsInTheModeEachViaItsLongestStreet() {
        val response = Json.parseToJsonElement(
            """{"trips":[${drive(600, "I-77")},${drive(2400, "Tryon St", mode = "walking")},${drive(660, "Graham St")},${drive(700, "Brevard St")},${drive(720, "N Davidson St")}]}""",
        ).jsonObject
        val plans = parseRoutePlans(response, TravelMode.Driving)
        assertEquals(listOf(600.0, 660.0, 700.0), plans.map { it.durationSeconds })
        assertEquals(listOf("I-77", "Graham St", "Brevard St"), plans.map { it.via })
    }

    @Test
    fun aModeWithNoTripOfItsOwnKeepsThePlannersTrips() {
        val response = Json.parseToJsonElement("""{"trips":[${drive(2400, "Tryon St", mode = "walking")}]}""").jsonObject
        assertEquals(listOf("Tryon St"), parseRoutePlans(response, TravelMode.Driving).map { it.via })
    }

    @Test
    fun aRideHasNoVia() {
        val plan = parse(
            """{"trips":[{"trip":{"tripStats":{"totalDuration":900},"segments":[
              {"mode":"walking","instructions":[{"type":"depart","text":"Walk","streetName":"Elm St","distance":300}]},
              {"mode":"transit","details":{"transitDetails":{"route":{"shortName":"11"}}}}]}}]}""",
        )!!
        assertNull(plan.via)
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

    private fun mixed(vararg modes: String) =
        """{"trip":{"tripStats":{"totalDuration":900},"segments":[${modes.joinToString(",") { """{"mode":"$it","duration":300,"geometry":[{"lat":35.2,"lng":-80.8},{"lat":35.21,"lng":-80.8}]}""" }}]}}"""

    @Test
    fun aTripThatMixesModesBeyondThePickedOneSaysWhich() {
        val response = Json.parseToJsonElement(
            """{"trips":[${mixed("walking", "transit", "walking")},${mixed("driving", "walking", "transit", "walking")},${mixed("biking", "transit", "walking")}]}""",
        ).jsonObject
        assertEquals(listOf(null, "parkAndRide", "transitBike"), parseRoutePlans(response, TravelMode.Transit).map { it.tripType })
        assertNull(parseRoutePlans(Json.parseToJsonElement("""{"trips":[${mixed("walking", "driving", "walking")}]}""").jsonObject, TravelMode.Driving).single().tripType)
    }
}
