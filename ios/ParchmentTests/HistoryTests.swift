import Foundation
@testable import Parchment
@testable import ParchmentKit
import Testing

/// `history.store.test.ts`.
@MainActor
struct HistoryStoreTests {
    private let banners = BannerStore()

    private func entry(_ log: Log, _ label: String = "Removed A", undo: (() throws -> Void)? = nil) -> HistoryStore.Entry {
        HistoryStore.Entry(label: label, undoneLabel: "Put A back", undo: { log.items.append("undo"); try undo?() },
                           redo: { log.items.append("redo") })
    }

    final class Log { var items: [String] = [] }
    struct Boom: Error {}

    @Test func undoAndRedoWalkTheChangeBackAndForth() async {
        let log = Log()
        let history = HistoryStore(banners: banners)
        history.record(entry(log))
        #expect(banners.banner?.text == "Removed A" && banners.banner?.actions.last?.title == String(localized: "general.undo"))
        await history.undo()
        #expect(log.items == ["undo"] && history.canRedo && !history.canUndo)
        #expect(banners.banner?.text == "Put A back" && banners.banner?.actions.map(\.title) == [String(localized: "general.redo")])
        await history.redo()
        #expect(log.items == ["undo", "redo"] && history.canUndo && !history.canRedo)
        #expect(banners.banner?.text == "Removed A")
    }

    @Test func aNewChangeDropsWhatWasUndone() async {
        let log = Log()
        let history = HistoryStore(banners: banners)
        history.record(entry(log))
        await history.undo()
        history.record(entry(log, "Saved B"))
        #expect(!history.canRedo)
        await history.redo()
        #expect(log.items == ["undo"])
    }

    @Test func changesMadeWhileUndoingAreNotRecordedAgain() async {
        let history = HistoryStore(banners: banners)
        let log = Log()
        history.record(HistoryStore.Entry(label: "A", undo: { history.record(self.entry(log, "echo")) }, redo: {}))
        await history.undo()
        #expect(!history.canUndo && history.canRedo)
    }

    @Test func aFailedUndoReportsItAndDropsTheChange() async {
        let log = Log()
        let history = HistoryStore(banners: banners)
        history.record(entry(log, undo: { throw Boom() }))
        await history.undo()
        #expect(banners.banner?.text == String(localized: "history.undoFailed"))
        #expect(!history.canUndo && !history.canRedo)
    }

    @Test func aChangeWithoutRedoOffersNone() async {
        let history = HistoryStore(banners: banners)
        history.record(HistoryStore.Entry(label: "A", undoneLabel: "B", undo: {}, redo: nil))
        await history.undo()
        #expect(banners.banner?.actions.isEmpty == true && !history.canRedo)
    }

    @Test func keysGoToTheNewestScopeThenTheLibraryAndSpareTextFields() async {
        let log = Log()
        let history = HistoryStore(banners: banners)
        history.record(entry(log))
        var scoped: [String] = []
        let releaseOuter = history.claim(.init(undo: { scoped.append("outer") }, redo: {}))
        let releaseInner = history.claim(.init(undo: { scoped.append("inner") }, redo: {}, allowInInput: true))
        #expect(history.undoKey())
        releaseInner()
        #expect(!history.undoKey(inTextField: true))
        #expect(history.undoKey())
        releaseOuter()
        #expect(scoped == ["inner", "outer"])
        #expect(!history.undoKey(inTextField: true))
        #expect(history.undoKey())
        for _ in 0..<5 { await Task.yield() }
        #expect(log.items == ["undo"])
    }

    @Test func keepsTheNewest50AndClears() {
        let log = Log()
        let history = HistoryStore(banners: banners)
        for i in 0..<60 { history.record(entry(log, "\(i)"), quiet: true) }
        #expect(banners.banner == nil)
        history.close()
        #expect(!history.canUndo)
    }
}
