import SwiftUI

/// `TransitRouteDetail.vue` and its panel, as Maps shows a transit line: the bullet and name pinned with the direction
/// and the followed run, then alerts on the line and its stops in order. The map draws the line while the page shows.
struct TransitRouteDetailView: View {
    let route: AppRoute

    @State private var model: TransitRouteModel
    @State private var attempt = 0
    @State private var portolan = PortolanStore.shared
    @State private var browser: BrowserPage?

    private let overlays = TransitRouteStore.shared
    private let router = Router.shared

    init(route: AppRoute) {
        self.route = route
        guard case .transitRoute(let feedId, let routeId, let query) = route else {
            _model = State(initialValue: TransitRouteModel(feedId: "", routeId: ""))
            return
        }
        _model = State(initialValue: TransitRouteModel(feedId: feedId, routeId: routeId, query: query))
    }

    var body: some View {
        Group {
            switch model.phase {
            case .loading: ScrollView { loading }
            case .loaded: if let line = model.route { content(line) }
            case .notFound:
                ContentUnavailableView("place.transit.routeNotFound", systemImage: "mappin.slash")
            case .unavailable(let offline): unavailable(offline: offline)
            }
        }
        .navigationTitle(model.route.map(Self.name) ?? "")
        .toolbar(model.phase == .loaded ? .hidden : .automatic, for: .navigationBar)
        .toolbar { SheetCloseRoom() }
        .presentationBackground(Color(.systemBackground))
        .environment(\.openInApp) { browser = BrowserPage(url: $0) }
        .fullScreenCover(item: $browser) { SafariView(url: $0.url).ignoresSafeArea() }
        .task(id: attempt) { await model.load() }
        .onChange(of: model.phase) { _, phase in if phase == .loaded, isTop { frame() } }
        .onChange(of: queryKey) { router.setQuery(model.query, for: route) }
        .onChange(of: isTop) { _, top in
            if top, model.phase == .loaded { frame() } else if !top { overlays.clear(key: overlayKey) }
        }
        .onDisappear { overlays.clear(key: overlayKey) }
    }

    private static func name(_ line: TransitRouteDetail) -> String {
        line.routeLongName?.nilIfEmpty ?? line.routeShortName?.nilIfEmpty ?? line.routeId
    }

    /// Pushed pages stay mounted under the one on top, so the map follows the top of the stack.
    private var isTop: Bool { router.contentStack.last == route }

    private var overlayKey: String { "\(model.feedId)/\(model.routeId)" }
    private var queryKey: String { "\(model.query.direction ?? "")|\(model.query.trip ?? "")" }

    private func content(_ line: TransitRouteDetail) -> some View {
        SwiftUI.TimelineView(.periodic(from: .now, by: 10)) { context in
            let now = context.date
            let stops = model.displayStops(now)
            ScrollView {
                VStack(alignment: .leading, spacing: PlacePanel.blockSpacing) {
                    ServiceAlerts(inEffect: model.inEffect(now), upcoming: model.upcoming(now), now: now, title: "place.transit.alerts.onThisLine")
                    VStack(alignment: .leading, spacing: 8) {
                        SectionHeader(title: "place.transit.stops")
                        RouteStopTimeline(model: model, stops: stops, now: now)
                    }
                }
                .padding(.horizontal, 16)
                .padding(.vertical, 16)
            }
            .safeAreaBar(edge: .top) { header(line, first: stops.first) }
            .scrollEdgeEffectStyle(.hard, for: .top)
            .onChange(of: model.overlay(now), initial: true) { _, overlay in if isTop { overlays.show(overlay) } }
        }
        .task(id: line.stops.first?.point) {
            await portolan.ensureBullets(at: line.stops.first?.point)
            await portolan.ensureStopIndex(at: line.stops.first?.point)
        }
        .task(id: model.alertQuery.key) { await model.loadAlerts() }
    }

    // MARK: Header

    private func header(_ line: TransitRouteDetail, first: TransitRouteDetail.Stop?) -> some View {
        VStack(alignment: .leading, spacing: 12) {
            PlaceTitleRow(title: Self.name(line), subtitle: subtitle(line)) {
                headerBullet(line, at: first?.point)
            }
            if model.directions.count > 1 { directionPicker }
            if model.followedTrip != nil { followedRun(line) }
        }
        .padding(.horizontal, 16)
        .padding(.top, 12)
        .padding(.bottom, 8)
    }

    /// The direction when there is no picker naming it, else the operator (*Open questions* 10).
    private func subtitle(_ line: TransitRouteDetail) -> String? {
        model.directions.count <= 1 ? model.activeDirection ?? line.agencyName?.nilIfEmpty : line.agencyName?.nilIfEmpty
    }

    private func headerBullet(_ line: TransitRouteDetail, at point: Coordinates?) -> some View {
        let type = RouteType.Value(gtfs: line.routeType)
        let curated = portolan.bullet(routeId: line.routeId, at: point, routeType: type,
                                      name: line.routeShortName?.nilIfEmpty ?? line.routeLongName)
        return RouteBullet(label: curated?.label.nilIfEmpty ?? line.routeShortName?.nilIfEmpty ?? line.routeId,
                           color: curated?.color ?? line.routeColor, textColor: curated?.color == nil ? line.routeTextColor : nil,
                           shape: curated?.shape, size: .lg)
            .padding(.top, 2)
    }

    /// Segments while both directions fit side by side, else a menu naming the one shown, as Maps switches a line.
    private var directionPicker: some View {
        let selection = Binding(get: { model.activeDirection ?? "" }, set: { model.setDirection($0) })
        return ViewThatFits(in: .horizontal) {
            Picker("place.transit.stops", selection: selection.animation(.smooth)) {
                ForEach(model.directions, id: \.self) { Text(verbatim: $0).tag($0) }
            }
            .pickerStyle(.segmented)
            .labelsHidden()
            .fixedSize()
            Menu {
                Picker("place.transit.stops", selection: selection.animation(.smooth)) {
                    ForEach(model.directions, id: \.self) { Text(verbatim: $0).tag($0) }
                }
            } label: {
                HStack(spacing: 6) {
                    Text(verbatim: model.activeDirection ?? "").lineLimit(1)
                    Image(systemName: "chevron.up.chevron.down").font(.footnote.weight(.semibold))
                }
                .font(.body.weight(.medium))
                .frame(maxWidth: .infinity, minHeight: 36, alignment: .leading)
                .padding(.horizontal, 12)
                .background(Color(.tertiarySystemFill), in: .rect(cornerRadius: 10, style: .continuous))
            }
            .buttonStyle(.plain)
        }
    }

    /// The run being followed, by where it's headed, with a way to stop.
    private func followedRun(_ line: TransitRouteDetail) -> some View {
        let type = t("place.transit.vehicleType.\(RouteType.key(RouteType.Value(gtfs: line.routeType)))", count: 1)
        let label = model.followedDestination.map { t("place.transit.followedRun", ["destination": $0]) }
            ?? t("place.transit.followedRunUnknown", ["type": type])
        return HStack(spacing: 10) {
            RouteVehicleDot(routeType: line.routeType, color: line.routeColor, textColor: line.routeTextColor, size: 20)
            Text(verbatim: label).font(.subheadline).lineLimit(1)
            Spacer(minLength: 0)
            Button { withAnimation(.smooth) { model.follow(nil) } } label: {
                Image(systemName: "xmark.circle.fill").font(.title3).symbolRenderingMode(.hierarchical).foregroundStyle(.secondary)
            }
            .buttonStyle(.plain)
            .frame(minWidth: 44, minHeight: 44)
            .accessibilityLabel(Text("place.transit.stopFollowing"))
        }
        .padding(.leading, 12)
        .frame(minHeight: 44)
        .background(Color(.tertiarySystemFill), in: .rect(cornerRadius: 10, style: .continuous))
        .transition(.opacity.combined(with: .move(edge: .top)))
    }

    // MARK: Map

    /// Fits the line and every stop, at zoom 15 or wider over 800 ms, against the sheet at half.
    private func frame() {
        guard let line = model.route else { return }
        let shape = (line.coordinates ?? []).compactMap { $0.count >= 2 ? Coordinates(lat: $0[1], lng: $0[0]) : nil }
        MapStore.shared.fit(shape + line.stops.map(\.point), maxZoom: 15, duration: 0.8)
        overlays.show(model.overlay(.now))
    }

    // MARK: States

    private var loading: some View {
        VStack(alignment: .leading, spacing: 16) {
            HStack(spacing: 12) {
                Capsule().fill(Color(.secondarySystemFill)).frame(width: 34, height: 34)
                Text.skeleton(words: 3).font(.title2.bold())
            }
            ForEach(0..<8, id: \.self) { _ in
                HStack(spacing: 16) {
                    Circle().fill(Color(.secondarySystemFill)).frame(width: 10, height: 10).padding(.leading, 9)
                    Text.skeleton(words: 3)
                }
                .frame(minHeight: 32)
            }
        }
        .padding(16)
        .redacted(reason: .placeholder)
        .shimmering()
        .accessibilityHidden(true)
    }

    @ViewBuilder
    private func unavailable(offline: Bool) -> some View {
        ContentUnavailableView {
            if offline {
                Label("offline.emptyState.title", systemImage: "wifi.slash")
            } else {
                Label("place.unavailable.title", systemImage: "tram")
            }
        } description: {
            Text(LocalizedStringKey(offline ? "offline.emptyState.description" : "place.unavailable.description"))
        } actions: {
            Button("offline.retry") { attempt += 1 }.buttonStyle(.bordered)
        }
    }
}
