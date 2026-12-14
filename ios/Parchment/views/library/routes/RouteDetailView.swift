import ParchmentKit
import SwiftUI

/// `RouteDetail.vue`, read-only: the header, the stats, GPX and Directions, and the More menu. The map draws the line
/// while the page is open and fits it once.
struct RouteDetailView: View {
    @Environment(MapStore.self) private var map
    let route: AppRoute

    @State private var actions = RouteActions()
    @State private var state = LoadState.loading
    @State private var gpxFile: URL?
    @State private var fitted = false
    @State private var sharing: ShareItem?

    private struct ShareItem: Identifiable {
        let url: URL
        var id: String { url.absoluteString }
    }

    private enum LoadState { case loading, loaded, notFound }

    private let store = RoutesStore.shared
    @Environment(Router.self) private var router

    var body: some View {
        List(selection: RouteInsightsStore.shared.climbSelection) {
            Group {
                Group {
                    if let saved {
                        content(saved)
                    } else if state == .notFound {
                        ContentUnavailableView(String(localized: "library.routeDetail.notFound"), systemImage: "point.topleft.down.to.point.bottomright.curvepath")
                    } else {
                        ProgressView().frame(maxWidth: .infinity).padding(.top, 40)
                    }
                }
                .bareListRow()
                if let saved, !saved.isUnreadable, let body = RouteEnvelope.body(saved), body.geometry.count > 1 {
                    RouteClimbSection(geometry: body.geometry, elevation: body.elevation)
                    RouteTurnSection(geometry: body.geometry, segments: body.segments)
                }
            }
            .bareRows()
        }
        .listStyle(.plain)
        .scrollContentBackground(.hidden)
        .pageBar(title: Text(verbatim: title)) {
            if let saved {
                Menu {
                    RouteMenuItems(route: saved, actions: actions, deleteTitle: "library.routeDetail.deleteRoute", onPage: true)
                } label: {
                    Label("general.more", systemImage: "ellipsis")
                }
            }
        }
        .toolbarTitleDisplayMode(.inline)
        .toolbar {
            ToolbarItem(placement: .title) { titleView }
        }
        .routeActions(actions)
        .sheet(item: $sharing) { item in
            ActivityView(url: item.url, title: saved.map(RouteEnvelope.title))
                .presentationDetents([.medium, .large])
        }
        .task(id: "\(id)|\(AccountScope.shared.current?.accountId ?? "")") { await load() }
        .onChange(of: saved) { _, saved in if let saved { show(saved) } }
        .onAppear { actions.onDeleted = { _ in router.back() } }
        .onDisappear { if store.openRoute?.id == id { store.openRoute = nil } }
    }

    private var id: String {
        if case .routeDetail(let id) = route { return id }
        return ""
    }

    private var saved: SavedRoute? { store.route(id) }

    /// The name gives up its middle rather than its end, so routes that share a start stay apart; VoiceOver and the
    /// pointer get it whole.
    private var titleView: some View {
        VStack(alignment: .leading, spacing: 0) {
            Text(verbatim: title)
                .font(.headline)
                .truncationMode(.middle)
                .help(title)
                .accessibilityAddTraits(.isHeader)
            if let saved {
                Text(verbatim: subtitle(saved)).font(.subheadline).foregroundStyle(.secondary)
            }
        }
        .lineLimit(1)
        .frame(maxWidth: .infinity, alignment: .leading)
    }

    private var title: String {
        saved.map(RouteEnvelope.title) ?? String(localized: "library.entities.routes.title.singular").capitalizedFirst
    }

    private func content(_ saved: SavedRoute) -> some View {
        VStack(alignment: .leading, spacing: 16) {
            if let description = saved.description?.nilIfEmpty {
                Text(verbatim: description).font(.subheadline).foregroundStyle(.secondary)
            }
            if saved.isUnreadable {
                InlineNotice("library.routeDetail.unreadable", systemImage: "lock")
            } else {
                actionsRow(saved)
                RouteStatsCard(stats: RouteEnvelope.stats(saved), insights: RouteEnvelope.body(saved).flatMap { body in
                    body.geometry.count > 1
                        ? RouteInsightsView(geometry: body.geometry, elevation: body.elevation, segments: body.segments, mode: saved.mode) : nil
                })
            }
        }
    }

    /// The mode, and Private for a sealed route, under the name.
    private func subtitle(_ saved: SavedRoute) -> String {
        ([RouteModes.label(saved.mode)] + (saved.isPrivate ? [String(localized: "library.privacy.schemes.user-e2ee.title")] : []))
            .joined(separator: " · ")
    }

    /// Maps' action row: equal glass tiles with Directions leading.
    private func actionsRow(_ saved: SavedRoute) -> some View {
        HStack(spacing: 8) {
            if let directions = directions(saved) {
                Button { router.push(directions) } label: {
                    ActionLabel(title: "directions.title", systemImage: "arrow.triangle.turn.up.right.diamond.fill", prominent: true)
                }
            }
            if !saved.isPrivate { linkButton(saved) }
            if let gpxFile {
                ShareLink(item: gpxFile) { ActionLabel(title: "library.routeDetail.gpx", systemImage: "arrow.down.doc") }
            } else {
                ActionLabel(title: "library.routeDetail.gpx", systemImage: "arrow.down.doc").disabled(true)
            }
        }
        .buttonStyle(.borderless)
    }

    /// Share makes the link and opens the share sheet; once a link exists it reads Copy link (`useShareLink`).
    @ViewBuilder
    private func linkButton(_ saved: SavedRoute) -> some View {
        if let link = store.shareLink(saved) {
            Button {
                UIPasteboard.general.url = link
                BannerStore.shared.show(String(localized: "library.routeDetail.linkCopied"))
            } label: {
                ActionLabel(title: "library.routeDetail.copyLink", systemImage: "link")
            }
        } else {
            Button {
                Task { if let url = await actions.shareLink(saved) { sharing = ShareItem(url: url) } }
            } label: {
                ActionLabel(title: "general.share", systemImage: "square.and.arrow.up")
            }
        }
    }

    /// From the first to the last waypoint in the route's mode: Directions holds two stops until 14d.
    private func directions(_ saved: SavedRoute) -> AppRoute? {
        guard let body = RouteEnvelope.body(saved), let first = body.waypoints.first, let last = body.waypoints.last,
              body.waypoints.count > 1
        else { return nil }
        let state = DirectionsUrlState(waypoints: [first, last].map { DirectionsUrlWaypoint(lat: $0.lat, lng: $0.lng, label: $0.name) },
                                       mode: RouteModes.directionsMode(saved.mode))
        return .directions(DirectionsQuery(url: DirectionsUrl.serialize(state)))
    }

    /// Unlike the web, the page reloads when its id or the account changes.
    private func load() async {
        fitted = false
        if let saved { show(saved) }
        guard AccountScope.shared.current != nil else { return }
        switch await store.fetch(id) {
        case .found: state = .loaded
        case .notFound: state = .notFound
        case .unavailable: state = saved == nil ? .notFound : .loaded
        }
    }

    /// Draws the line and frames it once, and writes the GPX for the share sheet.
    private func show(_ saved: SavedRoute) {
        store.openRoute = saved
        guard let body = RouteEnvelope.body(saved), !body.geometry.isEmpty else {
            gpxFile = nil
            return
        }
        if !fitted {
            fitted = true
            map.fit(body.geometry.map { Coordinates(lat: $0[1], lng: $0[0]) }, maxZoom: 17)
        }
        let name = RouteEnvelope.title(saved)
        let file = FileManager.default.temporaryDirectory.appending(path: GeoWrite.filename(name, extension: "gpx"))
        let gpx = RouteGpx.gpx(name: name, description: saved.description, mode: saved.mode, body: body)
        gpxFile = (try? gpx.write(to: file, atomically: true, encoding: .utf8)) != nil ? file : nil
    }
}

/// `RouteProfileStats`: the distance first and largest, then the time, climb and descent that aren't zero.
struct RouteStatsCard: View {
    let stats: RouteBody.Stats
    /// The route's charts, inside the card under the figures (`RouteInsights`).
    var insights: RouteInsightsView?

    @Environment(\.dynamicTypeSize) private var typeSize

    var body: some View {
        VStack(alignment: .leading, spacing: 12) {
            Text(verbatim: DistanceFormat.format(meters: stats.distance, units: AppStore.shared.unitSystem))
                .font(.title2.weight(.semibold))
                .monospacedDigit()
            if !items.isEmpty {
                let layout = typeSize.isAccessibilitySize ? AnyLayout(VStackLayout(alignment: .leading, spacing: 4))
                    : AnyLayout(HStackLayout(spacing: 20))
                layout {
                    ForEach(items, id: \.symbol) { item in
                        Label { Text(verbatim: item.value).monospacedDigit() } icon: { Image(systemName: item.symbol) }
                            .font(.subheadline)
                    }
                }
                .foregroundStyle(.secondary)
            }
            if let insights { insights.padding(.top, 4) }
        }
        .frame(maxWidth: .infinity, alignment: .leading)
        .padding(16)
        .insetCard()
    }

    private var items: [(symbol: String, value: String)] {
        var items: [(String, String)] = []
        if stats.duration > 0 { items.append(("clock", DurationFormat.long(stats.duration))) }
        if let gain = stats.elevationGain, gain > 0 { items.append(("arrow.up.right", elevation(gain))) }
        if let loss = stats.elevationLoss, loss > 0 { items.append(("arrow.down.right", elevation(loss))) }
        return items
    }

    private func elevation(_ meters: Double) -> String {
        OsmTagRows.elevation(meters, metric: AppStore.shared.unitSystem == .metric)
    }
}
