import Foundation
@testable import Parchment
import Testing

private func area(_ status: OfflineRegionStatus, _ percent: Int, total: Int = 100, failed: Int = 0) -> TileStatuses.OfflineArea {
    .init(status: status, percent: percent, total: total, failed: failed)
}

struct TileStatusTests {
    @Test func weightsTheOfflinePercentByEachSavingAreasSize() {
        let status = TileStatuses.offlineMaps([area(.downloading, 10, total: 300), area(.downloading, 90), area(.ready, 100)])
        #expect(status == TileStatus(indicator: .progress, text: .init(key: "offlineMaps.region.saving", params: ["percent": 30]), percent: 30))
    }

    @Test func averagesAreasWhoseSizeIsNotKnownYet() {
        #expect(TileStatuses.offlineMaps([area(.downloading, 20, total: 0), area(.downloading, 41, total: 0)])?.percent == 30)
    }

    @Test func showsSavingOverPausedAndPausedOverFailed() {
        #expect(TileStatuses.offlineMaps([area(.paused, 50), area(.downloading, 5)])?.text.key == "offlineMaps.region.saving")
        #expect(TileStatuses.offlineMaps([area(.failed, 100, failed: 2), area(.paused, 47)])
            == TileStatus(indicator: .none, text: .init(key: "offlineMaps.region.paused", params: ["percent": 47])))
    }

    @Test func countsFailedPartsAcrossAreasAndIsQuietAtRest() {
        #expect(TileStatuses.offlineMaps([area(.failed, 100, failed: 2), area(.failed, 100, total: 50, failed: 1)])
            == TileStatus(indicator: .none, text: .init(key: "dashboard.status.notSaved", count: 3), error: true))
        #expect(TileStatuses.offlineMaps([area(.ready, 100)]) == nil)
        #expect(TileStatuses.offlineMaps([]) == nil)
    }

    @Test func asksSpinWhileRunningThenSayWhatHappenedAway() {
        #expect(TileStatuses.ask(running: true, unseen: .done)?.indicator == .spinner)
        #expect(TileStatuses.ask(running: false, unseen: .done)?.text.key == "dashboard.status.answerReady")
        #expect(TileStatuses.ask(running: false, unseen: .error)?.error == true)
        #expect(TileStatuses.ask(running: false, unseen: nil) == nil)
    }

    @Test func putsInvitationsBeforeLiveSharing() {
        #expect(TileStatuses.lookout(invitations: 2, sharingWith: 1)
            == TileStatus(indicator: .dot, text: .init(key: "dashboard.status.invitations", count: 2)))
        #expect(TileStatuses.lookout(invitations: 0, sharingWith: 3)
            == TileStatus(indicator: .live, text: .init(key: "dashboard.status.sharing", count: 3)))
        #expect(TileStatuses.lookout(invitations: 0, sharingWith: 0) == nil)
    }

    @Test func showsRecordingAsLiveAndPausedAsText() {
        #expect(TileStatuses.timeline(.recording)?.indicator == .live)
        #expect(TileStatuses.timeline(.paused)?.text.key == "locationRecording.pausedIndefinitely")
        #expect(TileStatuses.timeline(.off) == nil)
    }

    @Test func countsOnlyTheTilesOwnQueuedChanges() {
        let queue: [TileStatuses.QueuedChange] = [.init(type: "bookmark:create", failed: false), .init(type: "bookmark:update", failed: false),
                                                  .init(type: "canvas:update", failed: true), .init(type: "canvas:create", failed: false)]
        #expect(TileStatuses.library(queue, tile: .collections)
            == TileStatus(indicator: .none, text: .init(key: "dashboard.status.pending", count: 2)))
        #expect(TileStatuses.library(queue, tile: .routes) == nil)
        #expect(TileStatuses.library(queue, tile: .canvases)?.error == true)
    }
}

@MainActor
struct AskUnseenTests {
    @Test func reportsAQuestionThatEndsWhileAskIsClosedUntilAskOpens() {
        let store = AskStore()
        store.enter()
        store.start("coffee near me", skill: nil, placeId: nil, point: nil, followUp: false)
        store.leave()
        store.apply(.done)
        #expect(store.unseen == .done)
        store.enter()
        #expect(store.unseen == nil)
    }

    @Test func reportsAFailureAndNothingForAnAnswerOnScreen() {
        let store = AskStore()
        store.start("coffee near me", skill: nil, placeId: nil, point: nil, followUp: false)
        store.fail("Couldn't answer that")
        store.apply(.done)
        #expect(store.unseen == .error)

        let open = AskStore()
        open.enter()
        open.start("coffee near me", skill: nil, placeId: nil, point: nil, followUp: false)
        open.apply(.done)
        #expect(open.unseen == nil)
    }
}
