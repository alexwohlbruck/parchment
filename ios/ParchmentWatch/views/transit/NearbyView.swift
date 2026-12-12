import ParchmentKit
import SwiftUI

/// What's leaving near the watch (31d): the nearest stations, a row per line and direction, then the saved stops.
struct NearbyView: View {
    @State private var store = NearbyStore.shared
    @State private var contexts = WatchContextStore.shared
    @State private var session = WatchSessionStore.shared
    @Environment(\.scenePhase) private var scenePhase

    var body: some View {
        TimelineView(.everyMinute) { timeline in
            let stations = store.stations(at: timeline.date)
            List {
                if store.state == .offline, let age = store.fetchedAt.flatMap({ WatchNearby.age(fetchedAt: $0, now: timeline.date) }) {
                    Text(verbatim: age)
                        .font(.footnote)
                        .foregroundStyle(.secondary)
                }
                if stations.isEmpty {
                    switch store.state {
                    case .loading: ProgressView().frame(maxWidth: .infinity)
                    case .noLocation: EmptyView()
                    case .loaded, .offline:
                        Text(t("platform.widget.nearby.none"))
                            .foregroundStyle(.secondary)
                    }
                }
                ForEach(stations) { station in
                    Section {
                        ForEach(station.lines) { line in
                            DepartureRow(station: station, line: line, now: timeline.date)
                        }
                    } header: {
                        StationHeader(station: station)
                    }
                }
                if let stops = contexts.context?.savedStops, !stops.isEmpty {
                    Section(t("watch.nearby.savedStops")) {
                        ForEach(stops) { stop in
                            NavigationLink(value: WatchPage.stop(stop)) {
                                Label(stop.name, systemImage: "mappin.and.ellipse")
                            }
                        }
                    }
                }
            }
        }
        .navigationTitle(t("platform.widget.nearby.title"))
        .toolbar {
            ToolbarItem(placement: .topBarTrailing) {
                Button {
                    Task { await store.refresh(context: contexts.context, api: session.api) }
                } label: {
                    Image(systemName: "arrow.clockwise")
                }
                .accessibilityLabel(t("platform.widget.refresh"))
                .handGestureShortcut(.primaryAction)
            }
        }
        .task(id: scenePhase) {
            while scenePhase == .active, !Task.isCancelled {
                await store.refresh(context: contexts.context, api: session.api)
                try? await Task.sleep(for: .seconds(WatchNearby.refreshEvery))
            }
        }
    }
}

/// The station's name, and the walk to it.
struct StationHeader: View {
    let station: NearbyStation

    var body: some View {
        VStack(alignment: .leading) {
            Text(verbatim: station.name)
            Text(verbatim: WatchNearby.walk(station.distance))
                .foregroundStyle(.secondary)
        }
        .accessibilityElement(children: .combine)
    }
}
