import AppIntents
import Foundation
import Observation
import ParchmentKit
import WidgetKit

/// Keeps the App Group snapshot, Spotlight, the quick actions and the widgets in step with the open account: rebuilt 2 s
/// after the Library changes, wiped when the account closes, without network or location. Also commits the share
/// extension's saves.
@MainActor
final class PlatformSnapshotService {
    static let shared = PlatformSnapshotService()

    private static let debounce: Duration = .seconds(2)
    /// Spotlight waits a little longer, as its index is the slower write.
    private static let spotlightDelay: Duration = .seconds(3)

    private var started = false
    private var pending: Task<Void, Never>?
    private var written: PlatformSnapshot?
    private var indexed: Indexed?

    /// What Spotlight holds, so an unchanged Library isn't indexed again.
    private struct Indexed: Equatable {
        var places: [PlatformSnapshot.Place]
        var collections: [String]
        var entries: [SpotlightEntries.Entry]
    }

    func start() {
        guard !started else { return }
        started = true
        observe()
        schedule()
    }

    /// Widgets reload when the app comes back, so a board or trip time catches up with what the app just saw.
    func didBecomeActive() {
        WidgetCenter.shared.reloadAllTimelines()
        WidgetFeedService.shared.refresh()
        Task { await PendingSharesService.commit() }
    }

    private func observe() {
        withObservationTracking {
            _ = inputs
        } onChange: {
            Task { @MainActor in
                self.observe()
                self.schedule()
            }
        }
    }

    private struct Inputs {
        var account: AccountSession?
        var bookmarks: [Bookmark]
        var collections: [Collection]
        var units: UnitSystem
        var mode: String
        var routes: [SavedRoute]
        var canvases: [SavedCanvas]
        var searches: [RecentSearchEntry]
    }

    private var inputs: Inputs {
        Inputs(account: AccountScope.shared.current, bookmarks: BookmarksStore.shared.bookmarks,
               collections: CollectionsStore.shared.collections, units: AppStore.shared.unitSystem,
               mode: DirectionsStore.shared.selectedMode, routes: RoutesStore.shared.routes, canvases: CanvasesStore.shared.canvases,
               searches: RecentsStore.shared.searches.newestFirst)
    }

    private func schedule() {
        pending?.cancel()
        pending = Task {
            try? await Task.sleep(for: Self.debounce)
            guard !Task.isCancelled else { return }
            await publish(inputs)
        }
    }

    private func publish(_ inputs: Inputs) async {
        guard let account = inputs.account else { return wipe() }
        await PendingSharesService.commit()
        let snapshot = PlatformSnapshotBuilder.make(
            server: account.server, userId: account.userId, units: inputs.units,
            mode: inputs.mode == SelectedMode.multi ? nil : inputs.mode,
            bookmarks: inputs.bookmarks, collections: inputs.collections,
            labels: .init(frequent: { t(Frequents.meta($0).labelKey) }, collection: { CollectionDisplay.title($0) })
        )
        WatchLinkService.shared.publish(snapshot)
        if snapshot != written {
            do {
                try PlatformSnapshotFile.write(snapshot)
            } catch {
                return
            }
            written = snapshot
            WidgetCenter.shared.reloadAllTimelines()
            WidgetFeedService.shared.refresh()
            ParchmentAppShortcuts.updateAppShortcutParameters()
        }
        let collections = inputs.collections.filter { !$0.isArchived && !$0.locked }
        let next = Indexed(places: snapshot.places, collections: collections.map(\.id),
                           entries: SpotlightEntries.make(routes: inputs.routes, canvases: inputs.canvases, searches: inputs.searches))
        guard next != indexed else { return }
        try? await Task.sleep(for: Self.spotlightDelay)
        guard !Task.isCancelled else { return }
        indexed = next
        QuickActions.update(snapshot)
        await SpotlightIndex.replace(places: snapshot.places, collections: collections, entries: next.entries)
    }

    private func wipe() {
        WatchLinkService.shared.accountClosed()
        guard written != nil || PlatformSnapshotFile.read() != nil else { return }
        written = nil
        indexed = nil
        QuickActions.update(nil)
        PlatformSnapshotFile.clear()
        PendingSharesFile.clear()
        WidgetFeedService.shared.wipe()
        WidgetCenter.shared.reloadAllTimelines()
        ParchmentAppShortcuts.updateAppShortcutParameters()
        Task { await SpotlightIndex.removeAll() }
    }
}
