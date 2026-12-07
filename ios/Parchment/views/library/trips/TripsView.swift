import SwiftUI

/// `Trips.vue`: the saved trips, newest first, with a search on the name. Readable rows open the trip page.
struct TripsView: View {
    @State private var query = ""
    @State private var actions = TripActions()
    @Environment(\.scenePhase) private var scenePhase

    private let store = SavedTripsStore.shared
    private let router = Router.shared

    var body: some View {
        List {
            ForEach(rows) { trip in
                if let page = trip.page {
                    Button { router.push(page) } label: { SavedTripRow(trip: trip, actions: actions) }
                        .buttonStyle(.plain)
                } else {
                    SavedTripRow(trip: trip, actions: actions)
                }
            }
        }
        .listStyle(.plain)
        .animation(.smooth, value: rows.map(\.id))
        .overlay { emptyState }
        .searchable(text: $query, placement: .navigationBarDrawer(displayMode: .always), prompt: Text("library.search.trips"))
        .tripActions(actions)
        .task { await store.refresh() }
        .refreshable { await store.refresh() }
        .onChange(of: scenePhase) { _, phase in
            if phase == .active { Task { await store.refresh() } }
        }
    }

    private var rows: [SavedTrip] {
        let needle = query.trimmingCharacters(in: .whitespaces).lowercased()
        guard !needle.isEmpty else { return store.unarchived }
        return store.unarchived.filter { TripActions.title($0).lowercased().contains(needle) }
    }

    @ViewBuilder
    private var emptyState: some View {
        if rows.isEmpty {
            if store.unarchived.isEmpty {
                if store.isFetching && !store.hasFetched {
                    ProgressView()
                } else if store.loadFailed && !store.hasFetched {
                    ContentUnavailableView {
                        Label("library.trips.loadFailed", systemImage: "exclamationmark.triangle")
                    } actions: {
                        Button("offline.retry") { Task { await store.refresh() } }
                            .buttonStyle(.bordered)
                            .controlSize(.small)
                    }
                } else {
                    ContentUnavailableView {
                        Label("library.trips.empty.title", systemImage: "bookmark")
                    } description: {
                        Text("library.trips.empty.description")
                    } actions: {
                        Button("directions.planRoute") { router.push(.directions()) }
                            .buttonStyle(.bordered)
                            .controlSize(.small)
                    }
                }
            } else if !query.isEmpty {
                LibraryEmptyState(kind: .noMatch { query = "" }, singular: String(localized: "library.entities.trips.title.singular"),
                                  plural: String(localized: "library.entities.trips.title.plural"))
            }
        }
    }
}
