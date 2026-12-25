import ParchmentKit
import SwiftUI

/// `PublicRoute.vue`: a route someone shared by link, read-only and open without an account: its stats, GPX, and the
/// line on the map, fitted.
struct PublicRouteView: View {
    @Environment(MapStore.self) private var map
    @Environment(Router.self) private var router
    let route: AppRoute

    private enum Phase { case loading, loaded(SavedRoute), gone }

    @State private var phase = Phase.loading
    @State private var gpxFile: URL?

    private let links = PublicLinkStore.shared
    private let routes = RoutesStore.shared

    var body: some View {
        ScrollView {
            switch phase {
            case .loading:
                ProgressView().padding(.top, 40)
            case .gone:
                ContentUnavailableView {
                    Label("library.publicRoute.gone.title", systemImage: "link")
                } description: {
                    Text("library.publicRoute.gone.description")
                }
                .padding(.top, 24)
            case .loaded(let shared):
                content(shared)
                    .padding(.horizontal, 20)
                    .padding(.vertical, 8)
            }
        }
        .pageBar(title: Text(verbatim: String(localized: "library.publicRoute.shared")))
        .navigationBarTitleDisplayMode(.inline)
        .task(id: token) { await load() }
        .onDisappear { if case .loaded(let shared) = phase, routes.openRoute?.id == shared.id { routes.openRoute = nil } }
    }

    private var token: String {
        if case .routePublic(let token) = route { return token }
        return ""
    }

    private func content(_ shared: SavedRoute) -> some View {
        VStack(alignment: .leading, spacing: 16) {
            HStack(spacing: 10) {
                ItemIcon(look: RouteModes.icon(shared.mode), size: .sm, variant: .ghost)
                Text(verbatim: title(shared)).font(.headline)
            }
            RouteStatsCard(stats: RouteEnvelope.stats(shared), insights: RouteEnvelope.body(shared).flatMap { body in
                body.geometry.count > 1
                    ? RouteInsightsView(geometry: body.geometry, elevation: body.elevation, segments: body.segments, mode: shared.mode) : nil
            })
            HStack(spacing: 8) {
                if let directions = RouteDetailView.directions(shared) {
                    Button { router.push(directions) } label: {
                        ActionLabel(title: "library.publicRoute.directions", systemImage: "arrow.triangle.turn.up.right.diamond.fill", prominent: true)
                    }
                }
                if let gpxFile {
                    ShareLink(item: gpxFile) { ActionLabel(title: "library.routeDetail.gpx", systemImage: "arrow.down.doc") }
                }
            }
            .buttonStyle(.borderless)
        }
    }

    /// The body's name; the owner's own sealed name when they open their link; else the mode's ("Cycling route").
    private func title(_ shared: SavedRoute) -> String {
        if let name = RouteEnvelope.body(shared)?.name?.nilIfEmpty { return name }
        if let name = shared.name?.nilIfEmpty { return name }
        return t("library.publicRoute.title.\(shared.mode)")
    }

    private func load() async {
        phase = .loading
        guard let server = links.server else { return phase = .gone }
        guard case .found(var shared) = await PublicLinksService().route(token: token, server: server), let body = RouteEnvelope.body(shared),
              !body.geometry.isEmpty
        else { return phase = .gone }
        if let account = AccountScope.shared.current, account.server == server, shared.row["userId"]?.stringValue == account.userId {
            shared = RouteEnvelope.hydrate(shared, seed: IdentityStore.shared.readableSeed, userId: account.userId)
        }
        phase = .loaded(shared)
        routes.openRoute = shared
        map.fit(body.geometry.map { Coordinates(lat: $0[1], lng: $0[0]) }, maxZoom: 17)
        let name = title(shared)
        let file = FileManager.default.temporaryDirectory.appending(path: GeoWrite.filename(name, extension: "gpx"))
        let gpx = RouteGpx.gpx(name: name, description: nil, mode: shared.mode, body: body)
        gpxFile = (try? gpx.write(to: file, atomically: true, encoding: .utf8)) != nil ? file : nil
    }
}
