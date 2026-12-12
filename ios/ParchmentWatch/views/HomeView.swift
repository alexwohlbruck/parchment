import ParchmentKit
import SwiftUI

/// The watch's home (31a): what's going on now, then one tap to each place.
struct HomeView: View {
    @State private var router = WatchRouter.shared
    @State private var contexts = WatchContextStore.shared
    @State private var times = TravelTimesStore.shared
    @State private var mirror = GuidanceMirrorStore.shared
    @State private var session = WatchSessionStore.shared
    @State private var nearby = NearbyStore.shared
    @State private var leaveBy = LeaveByStore.shared

    static let recentsShown = 3

    var body: some View {
        NavigationStack(path: $router.path) {
            List {
                if contexts.needsPhoneUpdate {
                    Text(t("watch.companion.update"))
                        .foregroundStyle(.secondary)
                }
                Section {
                    NavigationLink(value: WatchPage.map(.here)) {
                        Label(t("map.title"), systemImage: "map.fill")
                    }
                    if let state = mirror.state {
                        NavigationLink(value: WatchPage.guidance) { GuidanceRow(state: state) }
                    }
                    if let context = contexts.context {
                        places(context)
                    } else {
                        ProgressView()
                            .frame(maxWidth: .infinity)
                    }
                }
                if let recents = contexts.context?.recents, !recents.isEmpty {
                    Section(contexts.hasPhoneRecents ? t("general.recents") : t("watch.recents.onWatch")) {
                        ForEach(Array(recents.prefix(Self.recentsShown).enumerated()), id: \.offset) { _, recent in
                            RecentRow(recent: recent)
                        }
                    }
                }
                Section {
                    NavigationLink(value: WatchPage.offline) {
                        Label(t("watch.offline.title"), systemImage: "arrow.down.circle")
                    }
                    NavigationLink(value: WatchPage.account) {
                        Text(t("watch.account.signedInAs", ["handle": session.handle ?? contexts.context?.account.handle ?? ""]))
                            .font(.footnote)
                            .foregroundStyle(.secondary)
                    }
                }
            }
            .navigationTitle(AppInfo.nameShort)
            .toolbar {
                ToolbarItem(placement: .topBarTrailing) {
                    NavigationLink(value: WatchPage.search) {
                        Image(systemName: "magnifyingglass")
                    }
                    .accessibilityLabel(t("general.search"))
                }
            }
            .navigationDestination(for: WatchPage.self) { page in
                switch page {
                case .route(let destination, let subtitle): RouteOverviewView(destination: destination, subtitle: subtitle)
                case .saved: SavedPlacesView()
                case .steps(let steps): StepsView(steps: steps)
                case .guidance: GuidanceView()
                case .account: AccountView()
                case .guidanceSettings: GuidanceSettingsView()
                case .nearby: NearbyView()
                case .stop(let stop): StopBoardView(stop: stop)
                case .line(let station, let line): LineDeparturesView(station: station, line: line)
                case .search: SearchView()
                case .results(let query): SearchResultsView(query: query)
                case .result(let result): PlaceView(place: WatchPlaceRef(result), recent: true)
                case .place(let place): PlaceView(place: place)
                case .collections: CollectionsView()
                case .collection(let id): CollectionView(id: id)
                case .offline: OfflineMapsView()
                case .friends: FriendsView()
                case .friend(let handle): FriendView(handle: handle)
                case .map(let target): WatchMapView(target: target)
                case .marked(let id): MarkedLocationView(id: id)
                }
            }
        }
        .task {
            await contexts.refresh(api: session.api, maxAge: 60)
        }
        .task(id: contexts.context?.sentAt) {
            guard let context = contexts.context else { return }
            times.refresh(context, api: session.api)
            leaveBy.refresh(context, api: session.api)
        }
        .onChange(of: mirror.isGuiding) { _, guiding in
            if !guiding, router.path.last == .guidance { router.home() }
        }
    }

    @ViewBuilder
    private func places(_ context: WatchContext) -> some View {
        if context.frequents.isEmpty, context.favourites.isEmpty {
            Text(t("watch.home.noPlaces"))
                .foregroundStyle(.secondary)
        }
        ForEach(context.frequents) { place in
            PlaceRow(place: place, time: times.time(for: place, in: context, now: .now))
        }
        if !context.favourites.isEmpty {
            NavigationLink(value: WatchPage.saved) {
                Label {
                    Text(t("map.features.saved"))
                } icon: {
                    Image(systemName: "star.fill")
                        .foregroundStyle(.yellow)
                }
            }
        }
        if !contexts.collections.isEmpty {
            NavigationLink(value: WatchPage.collections) {
                Label {
                    Text(t("watch.home.collections"))
                } icon: {
                    Image(systemName: "folder.fill")
                        .foregroundStyle(.cyan)
                }
            }
        }
        NavigationLink(value: WatchPage.nearby) {
            Label {
                VStack(alignment: .leading) {
                    Text(t("platform.widget.nearby.title"))
                    if let station = nearby.stations.first {
                        Text(verbatim: station.name)
                            .font(.footnote)
                            .foregroundStyle(.secondary)
                            .lineLimit(1)
                    }
                }
            } icon: {
                Image(systemName: "tram.fill")
                    .foregroundStyle(.green)
            }
        }
        if !context.friends.isEmpty {
            NavigationLink(value: WatchPage.friends) {
                Label {
                    VStack(alignment: .leading) {
                        Text(t("platform.widget.friends.title"))
                        Text(verbatim: context.friends.prefix(3).map(\.name).formatted(.list(type: .and)))
                            .font(.footnote)
                            .foregroundStyle(.secondary)
                            .lineLimit(1)
                    }
                } icon: {
                    Image(systemName: "person.2.fill")
                        .foregroundStyle(.orange)
                }
            }
        }
    }
}

/// Home's guidance row: the next turn while the phone guides.
private struct GuidanceRow: View {
    let state: WatchGuidanceState

    var body: some View {
        Label {
            VStack(alignment: .leading) {
                Text(verbatim: WatchGuidanceDisplay.title(state))
                    .font(.headline)
                if let road = WatchGuidanceDisplay.road(state) {
                    Text(verbatim: road)
                        .font(.footnote)
                        .foregroundStyle(.secondary)
                        .lineLimit(2)
                }
            }
        } icon: {
            ManeuverGlyph(maneuver: state.maneuver, exit: state.roundaboutExit)
        }
        .accessibilityElement(children: .ignore)
        .accessibilityLabel(WatchGuidanceDisplay.spoken(state))
    }
}
