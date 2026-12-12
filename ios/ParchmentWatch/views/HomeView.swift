import ParchmentKit
import SwiftUI

/// The watch's home (31a): what's going on now, then one tap to each place.
struct HomeView: View {
    @State private var router = WatchRouter.shared
    @State private var contexts = WatchContextStore.shared
    @State private var times = TravelTimesStore.shared
    @State private var mirror = GuidanceMirrorStore.shared
    @State private var session = WatchSessionStore.shared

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
                }
                if let state = mirror.state {
                    Section {
                        NavigationLink(value: WatchPage.guidance) { GuidanceRow(state: state) }
                    }
                }
                if let context = contexts.context {
                    places(context)
                } else {
                    Text(t("watch.companion.needed"))
                        .foregroundStyle(.secondary)
                }
                Section {
                    NavigationLink(value: WatchPage.account) {
                        Text(t("watch.account.signedInAs", ["handle": session.handle ?? contexts.context?.account.handle ?? ""]))
                            .font(.footnote)
                            .foregroundStyle(.secondary)
                    }
                }
            }
            .navigationTitle(AppInfo.nameShort)
            .navigationDestination(for: WatchPage.self) { page in
                switch page {
                case .route(let destination, let subtitle): RouteOverviewView(destination: destination, subtitle: subtitle)
                case .saved: SavedPlacesView()
                case .steps(let steps): StepsView(steps: steps)
                case .guidance: GuidanceView()
                case .account: AccountView()
                case .map(let target): WatchMapView(target: target)
                }
            }
        }
        .task(id: contexts.context?.sentAt) {
            if let context = contexts.context { times.refresh(context, api: session.api) }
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
        } else {
            Section {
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
            }
        }
        let recents = context.recents.prefix(Self.recentsShown).compactMap { recent in
            recent.coordinates.map { (recent, WatchDestination(name: recent.title, coordinates: $0)) }
        }
        if !recents.isEmpty {
            Section(t("general.recents")) {
                ForEach(recents, id: \.1) { recent, destination in
                    NavigationLink(value: WatchPage.route(destination, subtitle: recent.subtitle)) {
                        Label {
                            VStack(alignment: .leading) {
                                Text(verbatim: recent.title)
                                    .lineLimit(2)
                                if let subtitle = recent.subtitle {
                                    Text(verbatim: subtitle)
                                        .font(.footnote)
                                        .foregroundStyle(.secondary)
                                        .lineLimit(1)
                                }
                            }
                        } icon: {
                            Image(systemName: "clock")
                                .foregroundStyle(.secondary)
                        }
                    }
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
