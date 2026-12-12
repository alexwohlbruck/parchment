package app.parchment.wear.lib.offline

import app.parchment.lib.watch.WatchOfflineArea
import org.junit.Assert.assertEquals
import org.junit.Test

class OfflineAreasTest {
    private fun area(id: String, phase: AreaPhase = AreaPhase.Pending, progress: Float = 0f, source: AreaSource = AreaSource.Watch) =
        OfflineArea(id, id, -80.86, 35.21, -80.83, 35.24, source, "watch-dark", 2, phase = phase, progress = progress)

    @Test
    fun aPendingPackWaitsForWifiThenTheCharger() {
        assertEquals(AreaStatus.WaitingWifi, areaStatus(area("a"), unmetered = false, charging = true))
        assertEquals(AreaStatus.WaitingCharge, areaStatus(area("a"), unmetered = true, charging = false))
        assertEquals(AreaStatus.Downloading(0), areaStatus(area("a"), unmetered = true, charging = false, needsCharging = false))
    }

    @Test
    fun oneShareCoversRenderingAndDownloading() {
        assertEquals(AreaStatus.Downloading(20), areaStatus(area("a", AreaPhase.Rendering, 0.4f), unmetered = true, charging = true))
        assertEquals(AreaStatus.Downloading(75), areaStatus(area("a", AreaPhase.Downloading, 0.5f), unmetered = true, charging = true))
        assertEquals(AreaStatus.Ready, areaStatus(area("a", AreaPhase.Ready), unmetered = false, charging = false))
        assertEquals(AreaStatus.Failed, areaStatus(area("a", AreaPhase.Failed), unmetered = true, charging = true))
    }

    @Test
    fun followsThePhonesListAndLeavesTheWatchsOwn() {
        val own = area("own")
        val kept = area("phone-1", AreaPhase.Ready, source = AreaSource.Phone)
        val gone = area("phone-2", AreaPhase.Ready, source = AreaSource.Phone).copy(packId = "p2")
        val phone = listOf(
            WatchOfflineArea("1", "Uptown", -80.86, 35.21, -80.83, 35.24),
            WatchOfflineArea("3", "NoDa", -80.82, 35.24, -80.80, 35.26),
        )
        val (next, removed) = syncPhoneAreas(listOf(own, kept, gone), phone, "watch-dark", 2, nowMs = 5)
        assertEquals(listOf("own", "phone-1", "phone-3"), next.map { it.id })
        assertEquals(listOf(gone), removed)
        assertEquals("Uptown", next[1].name)
        assertEquals(AreaPhase.Ready, next[1].phase)
        assertEquals(AreaSource.Phone, next[2].source)
    }

    @Test
    fun anAreaThePhoneRedrewIsFetchedAgain() {
        val kept = area("phone-1", AreaPhase.Ready, source = AreaSource.Phone).copy(packId = "p1")
        val (next, _) = syncPhoneAreas(listOf(kept), listOf(WatchOfflineArea("1", "Uptown", -80.9, 35.2, -80.8, 35.3)), "watch-dark", 2, nowMs = 5)
        assertEquals(AreaPhase.Pending, next.single().phase)
        assertEquals(null, next.single().packId)
    }
}
