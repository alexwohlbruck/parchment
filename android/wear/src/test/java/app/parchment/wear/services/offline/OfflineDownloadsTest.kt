package app.parchment.wear.services.offline

import app.parchment.lib.map.GeoBounds
import app.parchment.wear.lib.offline.AreaPhase
import app.parchment.wear.lib.offline.AreaSource
import app.parchment.wear.lib.offline.OFFLINE_CAP_BYTES
import app.parchment.wear.lib.offline.OfflineArea
import app.parchment.wear.services.map.RegionDownloader
import app.parchment.wear.services.map.RegionResult
import app.parchment.wear.stores.OfflineStore
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Test

class OfflineDownloadsTest {
    private val day = 24L * 60 * 60 * 1000

    private class FakeRegions(var answer: (String) -> RegionResult = { RegionResult.Done(1_000) }) : RegionDownloader {
        val downloads = mutableListOf<Pair<String, Boolean>>()
        val deleted = mutableListOf<String>()

        override suspend fun download(id: String, bounds: GeoBounds, refresh: Boolean, progress: (Float) -> Unit): RegionResult {
            downloads += id to refresh
            progress(0.5f)
            return answer(id)
        }

        override suspend fun delete(id: String) {
            deleted += id
        }
    }

    private fun area(id: String, phase: AreaPhase = AreaPhase.Pending, bytes: Long = 0, downloadedAtMs: Long = 0, usedAtMs: Long = 0) =
        OfflineArea(id, id, -80.86, 35.21, -80.83, 35.24, AreaSource.Watch, phase = phase, bytes = bytes, downloadedAtMs = downloadedAtMs, usedAtMs = usedAtMs)

    private fun store(vararg areas: OfflineArea) = OfflineStore(null).apply { update { areas.toList() } }

    @Test
    fun fetchesANewAreaAfterClearingAnyOldRegion() = runTest {
        val regions = FakeRegions()
        val store = store(area("a"))
        val percents = mutableListOf<Int>()
        assertEquals(DownloadRun.Done, OfflineDownloads(store, regions, clock = { 7 }).run { _, p -> percents += p })
        assertEquals(listOf("a"), regions.deleted)
        assertEquals(listOf("a" to false), regions.downloads)
        assertEquals(listOf(50), percents)
        val done = store.area("a")!!
        assertEquals(AreaPhase.Ready, done.phase)
        assertEquals(1_000L, done.bytes)
        assertEquals(7L, done.downloadedAtMs)
    }

    @Test
    fun resumesAnInterruptedDownloadWithoutDeletingIt() = runTest {
        val regions = FakeRegions()
        OfflineDownloads(store(area("a", AreaPhase.Downloading)), regions).run()
        assertEquals(emptyList<String>(), regions.deleted)
    }

    @Test
    fun aStalledNetworkWaitsForTheNextRun() = runTest {
        val store = store(area("a"))
        assertEquals(DownloadRun.Later, OfflineDownloads(store, FakeRegions { RegionResult.Later }).run())
        assertEquals(AreaPhase.Downloading, store.area("a")!!.phase)
    }

    @Test
    fun aFailedAreaStopsAsking() = runTest {
        val regions = FakeRegions { RegionResult.Failed }
        val store = store(area("a"))
        OfflineDownloads(store, regions).run()
        OfflineDownloads(store, regions).run()
        assertEquals(AreaPhase.Failed, store.area("a")!!.phase)
        assertEquals(1, regions.downloads.size)
    }

    @Test
    fun revalidatesAreasKeptOver60Days() = runTest {
        val regions = FakeRegions()
        val store = store(area("old", AreaPhase.Ready, downloadedAtMs = 0), area("new", AreaPhase.Ready, downloadedAtMs = 50 * day))
        OfflineDownloads(store, regions, clock = { 61 * day }).run()
        assertEquals(listOf("old" to true), regions.downloads)
        assertEquals(61 * day, store.area("old")!!.downloadedAtMs)
    }

    @Test
    fun dropsTheOldestUnusedAreaPastTheCap() = runTest {
        val regions = FakeRegions { RegionResult.Done(OFFLINE_CAP_BYTES / 2) }
        val store = store(
            area("stale", AreaPhase.Ready, bytes = OFFLINE_CAP_BYTES / 2, downloadedAtMs = 1, usedAtMs = 1),
            area("used", AreaPhase.Ready, bytes = OFFLINE_CAP_BYTES / 4, downloadedAtMs = 1, usedAtMs = 9),
            area("new"),
        )
        OfflineDownloads(store, regions, clock = { 10 }).run()
        assertEquals(listOf("used", "new"), store.areas.value.map { it.id })
        assertEquals(listOf("new", "stale"), regions.deleted)
    }

    @Test
    fun anAreaDeletedMidDownloadLeavesNoRegion() = runTest {
        lateinit var store: OfflineStore
        val regions = FakeRegions { id -> store.update { list -> list.filterNot { it.id == id } }; RegionResult.Done(1) }
        store = store(area("a"))
        OfflineDownloads(store, regions).run()
        assertEquals(listOf("a", "a"), regions.deleted)
    }
}
