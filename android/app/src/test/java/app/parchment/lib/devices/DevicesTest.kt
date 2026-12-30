package app.parchment.lib.devices

import app.parchment.lib.friends.FriendLocation
import app.parchment.lib.friends.LocationData
import app.parchment.lib.identity.DeviceEncryption
import app.parchment.types.Coordinates
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class DevicesTest {
    private val now = 1_800_000_000_000L

    private fun view(id: String, current: Boolean = false, primary: Boolean = false, seen: Long? = 60_000, reported: Long? = 60_000) =
        DeviceView(id, "android", "phone", isPrimary = primary, isCurrent = current, lastSeenAt = seen?.let { now - it },
            info = DeviceEncryption.Info(id, id), locationUpdatedAt = reported?.let { now - it })

    @Test
    fun aReportThatWontOpenReadsAsNoLocation() {
        val wire = DeviceWire("d1", "android", "tablet", encryptedInfo = "x", encryptedLocation = "y", locationNonce = "n",
            locationUpdatedAt = "2026-12-10T11:59:00.000Z")
        val device = Devices.open(wire, { DeviceEncryption.Info("Tab", "Tab") }, { error("bad tag") })
        assertEquals("Tab", device.info?.name)
        assertNull(device.location)
        assertNull(device.locationUpdatedAt)
    }

    @Test
    fun thisDeviceThenThePrimaryThenTheMostRecent() {
        val sorted = Devices.sorted(listOf(view("old", seen = 600_000), view("primary", primary = true, seen = 3_600_000), view("recent", seen = 0),
            view("this", current = true, seen = null)))
        assertEquals(listOf("this", "primary", "recent", "old"), sorted.map { it.id })
    }

    @Test
    fun freshForTenMinutesAndQuietAfterADay() {
        assertTrue(Devices.isFresh(view("a", reported = 599_000), now))
        assertFalse(Devices.isFresh(view("a", reported = 600_000), now))
        assertTrue(Devices.isPrimaryQuiet(view("p", seen = Devices.PRIMARY_QUIET_MS), now))
        assertFalse(Devices.isPrimaryQuiet(view("p"), now))
    }

    @Test
    fun theOfferAppearsOnlyOnAnotherDeviceWhileSharing() {
        val me = view("this", current = true)
        assertEquals(DeviceOffer.NoPrimary, Devices.offer(listOf(me), sharing = true, now))
        assertNull(Devices.offer(listOf(me), sharing = false, now))
        val quiet = view("pad", primary = true, seen = 25 * 3_600_000L)
        assertEquals(DeviceOffer.Quiet(quiet), Devices.offer(listOf(me, quiet), sharing = true, now))
        assertNull(Devices.offer(listOf(me, view("pad", primary = true)), sharing = true, now))
        assertNull(Devices.offer(listOf(view("this", current = true, primary = true)), sharing = true, now))
    }

    @Test
    fun theFriendListNamesTheDeviceSharingTheLocation() {
        val pad = view("pad", primary = true)
        assertNull(Devices.sharedFrom(listOf(pad), loaded = false))
        assertEquals(SharedFrom.Primary(pad), Devices.sharedFrom(listOf(view("this", current = true), pad), loaded = true))
        assertEquals(SharedFrom.Nowhere, Devices.sharedFrom(listOf(view("this", current = true)), loaded = true))
    }

    @Test
    fun namesAndKinds() {
        assertEquals("iphone", Devices.kindKey("ios", "phone"))
        assertEquals("ipad", Devices.kindKey("ios", "tablet"))
        assertEquals("tablet", Devices.kindKey("android", "tablet"))
        assertEquals("Google Pixel 9", Devices.model("Google", "Pixel 9"))
        assertEquals("Samsung SM-X710", Devices.model("samsung", "SM-X710"))
        assertEquals("motorola edge", Devices.model("motorola", "motorola edge"))
    }

    @Test
    fun reportsRideOnFixesAtTheirOwnPace() {
        assertTrue(Devices.isReportDue(null, now, still = true, pushRoute = true))
        assertFalse(Devices.isReportDue(now - 59_000, now, still = false, pushRoute = false))
        assertTrue(Devices.isReportDue(now - 60_000, now, still = false, pushRoute = false))
        assertFalse(Devices.isReportDue(now - 6 * 60_000, now, still = true, pushRoute = true))
        assertTrue(Devices.isReportDue(now - 6 * 60_000, now, still = true, pushRoute = false))
    }

    @Test
    fun aStillPhoneWithAPushRouteRefreshesFriendsEveryFifteenMinutes() {
        val here = Coordinates(40.0, -75.0)
        assertTrue(FriendLocation.shouldBroadcast(here, now, null, now - 6 * 60_000, here))
        assertFalse(FriendLocation.shouldBroadcast(here, now, null, now - 6 * 60_000, here, pushRoute = true))
        assertTrue(FriendLocation.shouldBroadcast(here, now, null, now - 15 * 60_000, here, pushRoute = true))
        assertEquals(300_000L, FriendLocation.stillIntervalMs(pushRoute = true))
        assertEquals(60_000L, FriendLocation.stillIntervalMs(pushRoute = false))
    }

    @Test
    fun theMapDrawsOtherDevicesWithALocationNeverTheOneInHand() {
        val at = LocationData(1.0, 2.0, timestamp = 0.0)
        val devices = listOf(view("this", current = true).copy(location = at), view("pad").copy(location = at), view("silent", reported = null))
        val markers = Devices.markers(devices, showAll = true, openDeviceId = null)
        assertEquals(listOf("pad"), markers.map { it.id })
        assertEquals(Coordinates(1.0, 2.0), markers.single().coordinates)
    }

    @Test
    fun withTheLayerOffOnlyTheOpenDeviceIsDrawn() {
        val at = LocationData(1.0, 2.0, timestamp = 0.0)
        val devices = listOf(view("pad").copy(location = at), view("phone").copy(location = at))
        assertTrue(Devices.markers(devices, showAll = false, openDeviceId = null).isEmpty())
        assertEquals(listOf("phone"), Devices.markers(devices, showAll = false, openDeviceId = "phone").map { it.id })
    }

    @Test
    fun aMarkerGoesStaleWithItsReport() {
        assertTrue(Devices.isFresh(now - 599_000, now))
        assertFalse(Devices.isFresh(now - Devices.FRESH_MS, now))
    }
}
