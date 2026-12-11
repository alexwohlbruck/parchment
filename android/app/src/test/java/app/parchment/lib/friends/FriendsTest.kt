package app.parchment.lib.friends

import app.parchment.lib.geo.distanceMeters
import app.parchment.lib.geo.projectLatLng
import app.parchment.lib.i18n.Translate
import app.parchment.lib.identity.friendDisplayName
import app.parchment.lib.identity.nameInitials
import app.parchment.lib.map.motion.MarkerPace
import app.parchment.lib.map.motion.MotionSample
import app.parchment.lib.map.motion.MovementInterpolation
import app.parchment.stores.friends.FriendsStore
import app.parchment.stores.friends.LocationSharingStore
import app.parchment.types.Coordinates
import app.parchment.types.Friendship
import app.parchment.types.ShareConfig
import java.time.Instant
import java.time.LocalDateTime
import java.time.ZoneId
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** 20b–20e's pure rules, with the web's cases: handles, the friend cache, locations, the broadcast gate, durations and motion. */
class FriendsTest {
    private val zone = ZoneId.of("America/New_York")
    private val t = Translate { key, args, _ -> if (args.isEmpty()) key else "$key${args.entries.sortedBy { it.key }.joinToString(",", "(", ")") { "${it.key}=${it.value}" }}" }

    private fun at(y: Int, m: Int, d: Int, h: Int, min: Int = 0): Instant = LocalDateTime.of(y, m, d, h, min).atZone(zone).toInstant()

    // 20b

    @Test
    fun handleInputNeedsThreeCharactersEachSideAndIsTrimmed() {
        assertTrue(isValidHandleInput("bob@b.example"))
        assertTrue(isValidHandleInput("  bob@b.example \n"))
        assertFalse(isValidHandleInput("bo@b.example"))
        assertFalse(isValidHandleInput("bob@ex"))
        assertFalse(isValidHandleInput("bob@b@example"))
        assertFalse(isValidHandleInput("bob"))
    }

    @Test
    fun cachedFriendsLoseTheirKeys() {
        val friend = Friendship("1", friendHandle = "bob@b.example", friendSigningKey = "s", friendEncryptionKey = "e", friendName = "Bob")
        val cached = FriendsStore.cacheableFriend(friend)
        assertNull(cached.friendSigningKey)
        assertNull(cached.friendEncryptionKey)
        assertEquals("Bob", cached.friendName)
    }

    @Test
    fun displayNameFallsBackToTheAlias() {
        assertEquals("bob", friendDisplayName(Friendship("1", friendHandle = "bob@b.example")))
        assertEquals("bob", friendDisplayName(Friendship("1", friendHandle = "bob@b.example", friendName = "")))
        assertEquals("BR", nameInitials("Bob Ray"))
    }

    // 20d

    @Test
    fun locationDataKeepsTheWebsOrderAndLeavesUnknownsOut() {
        val data = LocationData(40.7128, -74.006, accuracy = 12.0, timestamp = 1_767_323_045_000.0, battery = 0.5, batteryCharging = true)
        assertEquals("""{"lat":40.7128,"lng":-74.006,"accuracy":12,"timestamp":1767323045000,"battery":0.5,"batteryCharging":true}""", data.toJsonText())
        assertEquals(data, LocationData.parse(data.toJsonText()))
    }

    @Test
    fun outOfRangeLocationsAreDropped() {
        assertNull(LocationData.parse("""{"lat":91,"lng":0,"timestamp":1}"""))
        assertNull(LocationData.parse("""{"lat":0,"lng":-181,"timestamp":1}"""))
        assertNull(LocationData.parse("""{"lat":0,"lng":0}"""))
        assertNull(LocationData.parse("""{"lat":"1","lng":0,"timestamp":1}"""))
        assertNull(LocationData.parse("[]"))
        assertNotNull(LocationData.parse("""{"lat":-90,"lng":180,"timestamp":0}"""))
    }

    @Test
    fun staleAfterThirtyMinutesAndNewerIncludesEqual() {
        val now = 10_000_000L
        assertFalse(FriendLocation.isStale(now - 1_800_000, now))
        assertTrue(FriendLocation.isStale(now - 1_801_000, now))
        assertTrue(FriendLocation.isNewerSample(null, now))
        assertTrue(FriendLocation.isNewerSample(now, now))
        assertFalse(FriendLocation.isNewerSample(now, now - 1))
    }

    // 20e broadcaster

    @Test
    fun backoffDoublesFromTwoSecondsUpToFiveMinutes() {
        assertEquals(0L, FriendLocation.backoffMs(0))
        assertEquals(4_000L, FriendLocation.backoffMs(1))
        assertEquals(16_000L, FriendLocation.backoffMs(3))
        assertEquals(300_000L, FriendLocation.backoffMs(20))
    }

    @Test
    fun broadcastGate() {
        val now = 1_000_000L
        val here = Coordinates(40.0, -75.0)
        val twoMetres = projectLatLng(here, 2.0, 0.0, 1.0)
        val fourMetres = projectLatLng(here, 4.0, 0.0, 1.0)
        assertTrue(FriendLocation.shouldBroadcast(here, now, null, null, null))
        assertFalse(FriendLocation.shouldBroadcast(here, now, now + 1_000, null, null))
        assertFalse(FriendLocation.shouldBroadcast(fourMetres, now, null, now - 1_000, here))
        assertFalse(FriendLocation.shouldBroadcast(twoMetres, now, null, now - 10_000, here))
        assertTrue(FriendLocation.shouldBroadcast(fourMetres, now, null, now - 10_000, here))
        assertTrue(FriendLocation.shouldBroadcast(here, now, null, now - 300_000, here))
    }

    // 20e durations

    @Test
    fun shareExpiry() {
        val afternoon = at(2026, 11, 25, 15, 20)
        assertEquals(at(2026, 11, 25, 16, 20), ShareDuration.OneHour.expiry(afternoon, zone))
        assertEquals(at(2026, 11, 25, 19, 20), ShareDuration.FourHours.expiry(afternoon, zone))
        assertEquals(at(2026, 11, 26, 9), ShareDuration.Tomorrow.expiry(afternoon, zone))
        assertEquals(at(2026, 11, 26, 9), ShareDuration.Tomorrow.expiry(at(2026, 11, 26, 1, 30), zone))
        assertEquals(at(2026, 11, 27, 9), ShareDuration.Tomorrow.expiry(at(2026, 11, 26, 5), zone))
        assertEquals(at(2026, 12, 1, 9), ShareDuration.Tomorrow.expiry(at(2026, 11, 30, 22), zone))
        assertNull(ShareDuration.Indefinite.expiry(afternoon, zone))
    }

    @Test
    fun shareTimeLeftRounding() {
        val now = at(2026, 11, 25, 12)
        assertEquals(ShareDuration.Companion.TimeLeft.Minutes(14), ShareDuration.timeLeft(at(2026, 11, 25, 12, 14), now))
        assertEquals(ShareDuration.Companion.TimeLeft.Minutes(1), ShareDuration.timeLeft(now.plusSeconds(1), now))
        assertEquals(ShareDuration.Companion.TimeLeft.Hours(4), ShareDuration.timeLeft(at(2026, 11, 25, 15, 59), now))
        assertEquals(ShareDuration.Companion.TimeLeft.Hours(1), ShareDuration.timeLeft(at(2026, 11, 25, 13, 10), now))
        assertNull(ShareDuration.timeLeft(now, now))
        assertNull(ShareDuration.timeLeft(at(2026, 11, 25, 11), now))
    }

    @Test
    fun shareStatusSaysTomorrowOnlyForTheNextDay() {
        val now = at(2026, 11, 25, 12)
        val hour: (Instant) -> String = { "${it.atZone(zone).hour}:00" }
        assertEquals("friends.sharing.until(time=16:00) · friends.sharing.hoursLeft(n=4)", ShareDuration.formatStatus(at(2026, 11, 25, 16), t, hour, now, zone))
        assertEquals("friends.sharing.untilTomorrow(time=9:00) · friends.sharing.hoursLeft(n=21)", ShareDuration.formatStatus(at(2026, 11, 26, 9), t, hour, now, zone))
        assertEquals("friends.sharing.untilTurnedOff", ShareDuration.formatStatus(null, t, hour, now, zone))
    }

    @Test
    fun shareActiveUntilItsExpiry() {
        val now = Instant.ofEpochMilli(100_000)
        assertTrue(ShareDuration.isActive(true, null, now))
        assertTrue(ShareDuration.isActive(true, now.plusSeconds(1), now))
        assertFalse(ShareDuration.isActive(true, now, now))
        assertFalse(ShareDuration.isActive(false, null, now))
        assertTrue(LocationSharingStore.isActive(ShareConfig("a@b.c", true, "2026-01-02T03:04:05.000Z"), Instant.parse("2026-01-02T03:04:04Z").toEpochMilli()))
        assertFalse(LocationSharingStore.isActive(ShareConfig("a@b.c", true, "2026-01-02T03:04:05.000Z"), Instant.parse("2026-01-02T03:04:05Z").toEpochMilli()))
    }

    @Test
    fun locationFactsShowOnlyWhatIsKnown() {
        val facts = LocationFacts.rows(LocationData(1.0, 2.0, accuracy = 7.6, altitude = 0.0, speed = 0.3, heading = 271.4, timestamp = 0.0, battery = 0.5, batteryCharging = true), imperial = false, t)
        assertEquals(listOf("friends.detail.accuracy", "friends.detail.speed", "friends.detail.heading", "friends.detail.battery"), facts.map { it.label })
        assertEquals("friends.map.accuracy(meters=8)", facts[0].value)
        assertEquals("friends.detail.stationary", facts[1].value)
        assertEquals("271°", facts[2].value)
        assertEquals(true, facts[3].charging)
        assertEquals("22 mph", LocationFacts.rows(LocationData(1.0, 2.0, speed = 10.0, timestamp = 0.0), imperial = true, t).single().value)
    }

    // Motion

    private val origin = Coordinates(40.0, -75.0)

    private fun moving(speed: Double): (Double) -> Coordinates = { ms -> projectLatLng(origin, speed, 90.0, ms / 1000) }

    @Test
    fun markerPaceMatchesTheWeb() {
        assertTrue(MarkerPace.step(moving(0.0), 0.0, null, 1.0).move)
        val walker = MarkerPace.step(moving(1.4), 100.0, origin, 1.0)
        assertFalse(walker.move)
        assertEquals((0.5 - 0.14) / 1.4 * 1000, walker.nextMs!!, 10.0)
        assertEquals(500.0, MarkerPace.step(moving(1.4), 0.0, origin, 500.0).nextMs!!, 0.001)
        val rest = projectLatLng(origin, 3.0, 0.0, 1.0)
        assertEquals(MarkerPace.Step(rest, true, null), MarkerPace.step({ rest }, 0.0, origin, 50.0))
        assertFalse(MarkerPace.step({ rest }, 0.0, rest, 50.0).move)
    }

    @Test
    fun firstSampleJumpsAndLaterOnesGlideThenDeadReckon() {
        val first = MovementInterpolation.buildTrack(null, null, MotionSample(origin, 2.0, 90.0, 0.0), 0.0)
        assertEquals(0.0, first.segmentDuration, 0.0)
        val next = MotionSample(projectLatLng(origin, 6000.0, 90.0, 1.0), 2.0, 90.0, 1000.0)
        val track = MovementInterpolation.buildTrack(origin, first, next, 0.0)
        assertEquals(1000.0, track.segmentDuration, 0.0)
        assertNotNull(track.hermiteT0)
        assertNotNull(track.hermiteT1)
        assertEquals(origin, MovementInterpolation.predict(track, 0.0))
        assertEquals(20.0, distanceMeters(next.position, MovementInterpolation.predict(track, 11_000.0)), 0.5)
        assertEquals(next.position, MovementInterpolation.predict(track, 40_000.0))
    }

    @Test
    fun tweenIsClampedBetweenTwoHundredMillisecondsAndOneSecond() {
        val near = MotionSample(projectLatLng(origin, 1.0, 0.0, 1.0), null, null, 0.0)
        assertEquals(200.0, MovementInterpolation.buildTrack(origin, null, near, 0.0).segmentDuration, 0.0)
        assertEquals(0.0, MovementInterpolation.easeOut(0.0), 0.0)
        assertEquals(1.0, MovementInterpolation.easeOut(1.0), 0.0)
        assertEquals(0.875, MovementInterpolation.easeOut(0.5), 0.0)
    }

    // 22b

    @Test
    fun colorForHandleMatchesTheWeb() {
        val expected = mapOf(
            "alice@a.example" to "teal", "Bob@B.example" to "violet", "bob@b.example" to "violet", "zoë@café.example" to "iris",
            "李@例子.example" to "violet", "😀@e.x" to "forest", "a" to "coral", "" to "cobalt",
        )
        expected.forEach { (handle, color) -> assertEquals(handle, color, peopleColorName(handle)) }
    }
}
