import SwiftUI
import Observation

/// What the trip menu does (`SavedTripCard`): rename in a prompt, archive with Undo, and delete after a confirmation
/// with Undo, which saves the trip again.
@Observable
final class TripActions {
    var renaming: SavedTrip?
    var newName = ""
    var deleting: SavedTrip?

    @ObservationIgnored private let store: SavedTripsStore
    @ObservationIgnored private let banners: BannerStore

    init(store: SavedTripsStore = .shared, banners: BannerStore = .shared) {
        self.store = store
        self.banners = banners
    }

    static func title(_ trip: SavedTrip) -> String {
        trip.name?.nilIfEmpty ?? String(localized: "library.entities.trips.untitled")
    }

    func rename(_ trip: SavedTrip) {
        newName = Self.title(trip)
        renaming = trip
    }

    func saveName() {
        guard let trip = renaming else { return }
        let name = newName.trimmingCharacters(in: .whitespacesAndNewlines)
        renaming = nil
        guard !name.isEmpty else { return }
        Task {
            do { try await store.rename(trip, to: name) } catch { banners.error(String(localized: "library.trips.saveFailed")) }
        }
    }

    func confirmDelete(_ trip: SavedTrip) { deleting = trip }

    func delete(_ trip: SavedTrip) {
        let name = Self.title(trip)
        Task {
            do {
                try await store.delete(trip)
                guard trip.body != nil else { return banners.show(t("history.deleted", ["name": name])) }
                banners.undoable(t("history.deleted", ["name": name]), undone: t("history.restored", ["name": name])) { [store] in
                    try await store.restore(trip)
                } redo: { [store] in
                    try await store.delete(trip)
                }
            } catch {
                banners.error(String(localized: "library.trips.deleteFailed"))
            }
        }
    }

    func setArchived(_ trip: SavedTrip, _ archived: Bool) {
        Task {
            do {
                try await store.setArchived(trip, archived)
                banners.show(String(localized: archived ? "services.archive.archived" : "services.archive.unarchived"),
                             actions: [BannerStore.Action(title: String(localized: "general.undo")) { [store] in
                                 Task { try? await store.setArchived(trip, !archived) }
                             }])
            } catch {
                banners.error(String(localized: "services.archive.error"))
            }
        }
    }
}

struct TripMenuItems: View {
    let trip: SavedTrip
    let actions: TripActions

    var body: some View {
        Button("library.trips.rename", systemImage: "pencil") { actions.rename(trip) }
        Button(trip.isArchived ? "general.unarchive" : "general.archive",
               systemImage: trip.isArchived ? "tray.and.arrow.up" : "archivebox") {
            actions.setArchived(trip, !trip.isArchived)
        }
        Divider()
        Button("general.delete", systemImage: "trash", role: .destructive) { actions.confirmDelete(trip) }
    }
}

extension View {
    func tripActions(_ actions: TripActions) -> some View {
        modifier(TripActionsModifier(actions: actions))
    }
}

private struct TripActionsModifier: ViewModifier {
    @Bindable var actions: TripActions

    func body(content: Content) -> some View {
        content
            .alert("library.trips.rename",
                   isPresented: Binding(get: { actions.renaming != nil }, set: { if !$0 { actions.renaming = nil } })) {
                TextField(String(localized: "library.trips.rename"), text: $actions.newName)
                Button("general.save") { actions.saveName() }
                Button("general.cancel", role: .cancel) {}
            }
            .confirmationDialog(
                t("library.dialog.deleteTrip.title", ["name": actions.deleting.map(TripActions.title) ?? ""]),
                isPresented: Binding(get: { actions.deleting != nil }, set: { if !$0 { actions.deleting = nil } }),
                titleVisibility: .visible,
                presenting: actions.deleting
            ) { trip in
                Button("general.delete", role: .destructive) { actions.delete(trip) }
                Button("general.cancel", role: .cancel) {}
            } message: { _ in
                Text("library.dialog.deleteTrip.description")
            }
    }
}
