import ParchmentKit
import SwiftUI

/// `TransitRouteDetail.vue` and its panel, as Maps shows a transit line: the bullet and name pinned with the direction
/// and the followed run, then alerts on the line and its stops in order. The map draws the line while the page shows.
struct TransitRouteDetailView: View {
    let route: AppRoute

    @State private var model: TransitRouteModel
    @State private var attempt = 0
    @State private var portolan = PortolanStore.shared
    @State private var browser: BrowserPage?
    @State private var headerWidth: CGFloat = 0
    @Environment(\.scenePhase) private var scenePhase
    @Environment(\.locale) private var locale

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
            case .loading: ScrollView { loading }.scrollIndicators(.hidden).scrollDisabled(true)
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
            if top, model.phase == .loaded { frame() } else if !top { leaveMap() }
        }
        .onDisappear { leaveMap() }
    }

    private static func name(_ line: TransitRouteDetail) -> String {
        line.routeLongName?.nilIfEmpty ?? line.routeShortName?.nilIfEmpty ?? line.routeId
    }

    /// Pushed pages stay mounted under the one on top, so the map follows the top of the stack.
    private var isTop: Bool { router.contentStack.last == route }

    private var overlayKey: String { "\(model.feedId)/\(model.routeId)" }
    private var queryKey: String { "\(model.query.direction ?? "")|\(model.query.trip ?? "")|\(model.query.vehicle ?? "")" }

    private func content(_ line: TransitRouteDetail) -> some View {
        SwiftUI.TimelineView(.periodic(from: .now, by: 10)) { context in
            let now = context.date
            let stops = model.displayStops(now)
            ScrollView {
                VStack(alignment: .leading, spacing: PlacePanel.blockSpacing) {
                    ServiceAlerts(inEffect: model.inEffect(now), upcoming: model.upcoming(now), now: now, title: "place.transit.alerts.onThisLine")
                    if !stops.isEmpty {
                        VStack(alignment: .leading, spacing: 8) {
                            SectionHeader(title: "place.transit.stops")
                            RouteStopTimeline(model: model, stops: stops, now: now)
                        }
                    }
                }
                .padding(.horizontal, 16)
                .padding(.vertical, 16)
            }
            .safeAreaBar(edge: .top) { header(line, now: now) }
            .scrollEdgeEffectStyle(.hard, for: .top)
            .onChange(of: overlay(now), initial: true) { _, overlay in if isTop { overlays.show(overlay) } }
            .onChange(of: model.runningAtStops(now), initial: true) { _, running in
                if isTop { StopServiceStore.shared.publish(.route(overlayKey), running) }
            }
            .onChange(of: model.vehicleDrawing(now), initial: true) { _, drawing in
                if isTop { overlays.show(vehicles: drawing, key: overlayKey) { id in withAnimation(.smooth) { model.selectVehicle(id) } } }
            }
        }
        .task(id: scenePhase == .active && isTop) {
            if scenePhase == .active && isTop { await model.pollVehicles() }
        }
        .task(id: line.stops.first?.point) {
            await portolan.ensureBullets(at: line.stops.first?.point)
            await portolan.ensureStopIndex(at: line.stops.first?.point)
        }
        .task(id: model.alertQuery.key) { await model.loadAlerts() }
        .onChange(of: curatedBullet(line)?.color, initial: true) { _, color in model.useCuratedColor(color) }
    }

    // MARK: Header

    private func header(_ line: TransitRouteDetail, now: Date) -> some View {
        VStack(alignment: .leading, spacing: 12) {
            PlaceTitleRow(title: Self.name(line), subtitle: subtitle(line)) {
                headerBullet(line)
            }
            if model.directions.count > 1 { directionPicker }
            let onRoute = model.vehiclesOnRoute(now)
            if !onRoute.isEmpty, model.followedTrip == nil || model.selectedVehicle != nil {
                vehiclePicker(line, onRoute, now: now)
            }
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

    private func curatedBullet(_ line: TransitRouteDetail) -> PortolanBullet? {
        portolan.bullet(routeId: line.routeId, at: line.stops.first?.point, routeType: RouteType.Value(gtfs: line.routeType),
                        name: line.routeShortName?.nilIfEmpty ?? line.routeLongName)
    }

    private func headerBullet(_ line: TransitRouteDetail) -> some View {
        let curated = curatedBullet(line)
        return RouteBullet(label: curated?.label.nilIfEmpty ?? line.routeShortName?.nilIfEmpty ?? line.routeId,
                           color: line.routeColor, textColor: line.routeTextColor, shape: curated?.shape, size: .lg)
    }

    /// Segments across the card while both directions fit in half of it, else a menu naming the one shown, as Maps
    /// switches a line.
    @ViewBuilder
    private var directionPicker: some View {
        let selection = Binding(get: { model.activeDirection ?? "" }, set: { model.setDirection($0) })
        Group {
            if Self.segmentsFit(model.directions, width: headerWidth) {
                Picker("place.transit.stops", selection: selection.animation(.smooth)) {
                    ForEach(model.directions, id: \.self) { Text(verbatim: $0).tag($0) }
                }
                .pickerStyle(.segmented)
                .labelsHidden()
            } else {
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
                    .frame(maxWidth: .infinity, minHeight: 44, alignment: .leading)
                    .padding(.horizontal, 12)
                    .background(Color(.tertiarySystemFill), in: .rect(cornerRadius: 10, style: .continuous))
                }
                .buttonStyle(.plain)
            }
        }
        .onGeometryChange(for: CGFloat.self) { $0.size.width } action: { headerWidth = $0 }
    }

    /// Each label with a segment's padding fits in its half; until the width is known, it doesn't.
    private static func segmentsFit(_ labels: [String], width: CGFloat) -> Bool {
        let font = UIFont.systemFont(ofSize: 13, weight: .medium)
        return width > 0 && labels.allSatisfy { ($0 as NSString).size(withAttributes: [.font: font]).width + 24 <= width / CGFloat(labels.count) }
    }

    private struct VehicleRow {
        var placed: VehicleOnRoute
        var stop: String?
        var meters: Double?
        var id: String { placed.vehicle.vehicleId }
    }

    /// Each vehicle by the stop it's nearest and how far it is from you, the closest first.
    private func vehicleRows(_ onRoute: [VehicleOnRoute], now: Date) -> [VehicleRow] {
        let stops = model.servedStops(now)
        let you = MapStore.shared.engine?.userLocation
        let rows = onRoute.map { placed -> VehicleRow in
            let index = placed.fractionBetweenStops < 0.5 ? max(0, placed.nearestStopIndex - 1) : placed.nearestStopIndex
            let meters: Double? = you.map { Geodesy.distanceMeters($0, placed.vehicle.point) }
            return VehicleRow(placed: placed, stop: stops.indices.contains(index) ? stops[index].stopName : nil, meters: meters)
        }
        return rows.stableSorted { ($0.meters ?? .infinity) < ($1.meters ?? .infinity) }
    }

    /// The vehicles in the shown direction as a menu; picking the chosen one again lets it go.
    private func vehiclePicker(_ line: TransitRouteDetail, _ onRoute: [VehicleOnRoute], now: Date) -> some View {
        let rows = vehicleRows(onRoute, now: now)
        let typeKey = RouteType.key(RouteType.Value(gtfs: line.routeType))
        let type = t("place.transit.vehicleType.\(typeKey)", count: onRoute.count)
        let selected = rows.first { $0.id == model.selectedVehicle }
        let title = selected.map { near($0.stop) } ?? t("place.transit.activeVehicles", ["count": onRoute.count, "type": type])
        return Menu {
            ForEach(Array(rows.enumerated()), id: \.element.id) { i, row in
                vehicleItem(row, closest: i == 0 && row.meters != nil, typeKey: typeKey, now: now)
            }
        } label: {
            HStack(spacing: 10) {
                RouteVehicleDot(routeType: line.routeType, color: line.routeColor, textColor: line.routeTextColor, size: 20)
                Text(verbatim: title).lineLimit(1)
                Spacer(minLength: 0)
                Image(systemName: "chevron.up.chevron.down").font(.footnote.weight(.semibold)).foregroundStyle(.secondary)
            }
            .font(.subheadline.weight(.medium))
            .padding(.horizontal, 12)
            .frame(minHeight: 44)
            .background(Color(.tertiarySystemFill), in: .rect(cornerRadius: 10, style: .continuous))
        }
        .buttonStyle(.plain)
        .sensoryFeedback(.selection, trigger: model.selectedVehicle)
    }

    private func vehicleItem(_ row: VehicleRow, closest: Bool, typeKey: String, now: Date) -> some View {
        let distance: String? = row.meters.map { DistanceFormat.format(meters: $0, units: AppStore.shared.unitSystem, locale: locale) }
        let detail = [closest ? t("place.transit.closestVehicle") : nil, distance, VehicleLabel.updated(row.placed.vehicle, now: now)].compactMap { $0 }
        let icon = row.id == model.selectedVehicle ? "checkmark" : closest ? "location.fill" : RouteVehicleDot.symbol(typeKey)
        return Button { withAnimation(.smooth) { model.selectVehicle(row.id) } } label: {
            Label {
                Text(verbatim: near(row.stop))
                Text(verbatim: detail.joined(separator: " · "))
            } icon: {
                Image(systemName: icon)
            }
        }
    }

    private func near(_ stop: String?) -> String {
        stop.map { t("place.transit.nearStop", ["stop": $0]) } ?? t("place.transit.selectVehicle", ["type": ""])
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
        overlays.show(overlay(.now))
        StopServiceStore.shared.publish(.route(overlayKey), model.runningAtStops(.now))
    }

    private func leaveMap() {
        overlays.clear(key: overlayKey)
        StopServiceStore.shared.publish(.route(overlayKey), nil)
    }

    private func overlay(_ now: Date) -> TransitRouteOverlay? {
        model.overlay(now) { routes, point in portolan.stopBullets(routes, at: point).map(\.drawn) }
    }

    // MARK: States

    /// The page's own shape while it loads: the bullet and name, the switcher, then stops down the spine.
    private var loading: some View {
        VStack(alignment: .leading, spacing: 12) {
            HStack(spacing: 12) {
                Capsule().fill(Color(.secondarySystemFill)).frame(width: 52, height: 34)
                Text.skeleton(words: 3).font(.title2.bold())
            }
            RoundedRectangle(cornerRadius: 8, style: .continuous).fill(Color(.secondarySystemFill)).frame(height: 32)
            Text.skeleton(words: 1).font(.title3.bold()).padding(.top, 12)
            VStack(alignment: .leading, spacing: 0) {
                ForEach(0..<8, id: \.self) { _ in
                    HStack(spacing: 8) {
                        Circle().fill(Color(.secondarySystemFill)).frame(width: 9, height: 9).frame(width: 28)
                        Text.skeleton(words: 3)
                    }
                    .frame(minHeight: 44)
                }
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
