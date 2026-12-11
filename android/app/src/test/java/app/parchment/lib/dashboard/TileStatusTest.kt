package app.parchment.lib.dashboard

import app.parchment.stores.ask.AskStore
import app.parchment.types.AskEvent
import app.parchment.types.OfflineRegionStatus
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

private fun area(status: OfflineRegionStatus, percent: Int, total: Int = 100, failed: Int = 0) = OfflineAreaProgress(status, percent, total, failed)

class TileStatusTest {
    @Test fun weightsTheOfflinePercentByEachSavingAreasSize() {
        val status = offlineMapsStatus(listOf(area(OfflineRegionStatus.Downloading, 10, 300), area(OfflineRegionStatus.Downloading, 90), area(OfflineRegionStatus.Ready, 100)))
        assertEquals(TileStatus(TileStatus.Indicator.Progress, TileStatus.Label("offlineMaps.region.saving", params = mapOf("percent" to 30)), percent = 30), status)
    }

    @Test fun averagesAreasWhoseSizeIsNotKnownYet() {
        assertEquals(30, offlineMapsStatus(listOf(area(OfflineRegionStatus.Downloading, 20, 0), area(OfflineRegionStatus.Downloading, 41, 0)))?.percent)
    }

    @Test fun showsSavingOverPausedAndPausedOverFailed() {
        assertEquals("offlineMaps.region.saving", offlineMapsStatus(listOf(area(OfflineRegionStatus.Paused, 50), area(OfflineRegionStatus.Downloading, 5)))?.text?.key)
        assertEquals(
            TileStatus(TileStatus.Indicator.None, TileStatus.Label("offlineMaps.region.paused", params = mapOf("percent" to 47))),
            offlineMapsStatus(listOf(area(OfflineRegionStatus.Failed, 100, failed = 2), area(OfflineRegionStatus.Paused, 47))),
        )
    }

    @Test fun countsFailedPartsAcrossAreasAndIsQuietAtRest() {
        assertEquals(
            TileStatus(TileStatus.Indicator.None, TileStatus.Label("dashboard.status.notSaved", count = 3), error = true),
            offlineMapsStatus(listOf(area(OfflineRegionStatus.Failed, 100, failed = 2), area(OfflineRegionStatus.Failed, 100, 50, 1))),
        )
        assertNull(offlineMapsStatus(listOf(area(OfflineRegionStatus.Ready, 100))))
        assertNull(offlineMapsStatus(emptyList()))
    }

    @Test fun askSpinsWhileRunningThenSaysWhatHappenedAway() {
        assertEquals(TileStatus.Indicator.Spinner, askStatus(true, AskUnseen.Done)?.indicator)
        assertEquals("dashboard.status.answerReady", askStatus(false, AskUnseen.Done)?.text?.key)
        assertTrue(askStatus(false, AskUnseen.Error)!!.error)
        assertNull(askStatus(false, null))
    }

    @Test fun putsInvitationsBeforeLiveSharing() {
        assertEquals(TileStatus(TileStatus.Indicator.Dot, TileStatus.Label("dashboard.status.invitations", count = 2)), lookoutStatus(2, 1))
        assertEquals(
            TileStatus(TileStatus.Indicator.Live, TileStatus.Label("dashboard.status.sharing", count = 3)),
            lookoutStatus(0, 3),
        )
        assertNull(lookoutStatus(0, 0))
    }

    @Test fun showsRecordingAsLiveAndPausedAsText() {
        assertEquals(TileStatus.Indicator.Live, timelineStatus(Recording.Recording)?.indicator)
        assertEquals("locationRecording.pausedIndefinitely", timelineStatus(Recording.Paused)?.text?.key)
        assertNull(timelineStatus(Recording.Off))
    }

    @Test fun countsOnlyTheTilesOwnQueuedChanges() {
        val queue = listOf(QueuedChange("bookmark:create", false), QueuedChange("bookmark:update", false), QueuedChange("canvas:update", true), QueuedChange("canvas:create", false))
        assertEquals(
            TileStatus(TileStatus.Indicator.None, TileStatus.Label("dashboard.status.pending", count = 2)),
            libraryStatus(queue, LibraryQueueTile.Collections),
        )
        assertNull(libraryStatus(queue, LibraryQueueTile.Routes))
        assertTrue(libraryStatus(queue, LibraryQueueTile.Canvases)!!.error)
    }

    @Test fun reportsAQuestionThatEndsWhileAskIsClosedUntilAskOpens() {
        val store = AskStore { 0 }
        store.enter()
        store.start("coffee near me", null, null, null, followUp = false)
        store.leave()
        store.apply(AskEvent.Done)
        assertEquals(AskUnseen.Done, store.state.value.unseen)
        store.enter()
        assertNull(store.state.value.unseen)
    }

    @Test fun reportsAFailureAndNothingForAnAnswerOnScreen() {
        val store = AskStore { 0 }
        store.start("coffee near me", null, null, null, followUp = false)
        store.fail("Couldn't answer that")
        store.apply(AskEvent.Done)
        assertEquals(AskUnseen.Error, store.state.value.unseen)

        val open = AskStore { 0 }
        open.enter()
        open.start("coffee near me", null, null, null, followUp = false)
        open.apply(AskEvent.Done)
        assertNull(open.state.value.unseen)
    }
}
