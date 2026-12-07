import SwiftUI

/// The line page's stops in order (`TransitRouteDetailPanel.vue`'s timeline), as Maps draws a line: the spine and dots
/// in the line's colour down a leading column, each stop's name opening its station, the other lines there as
/// bullets opening theirs, and the followed run's time at each call with its timetable position on the spine.
struct RouteStopTimeline: View {
    let model: TransitRouteModel
    let stops: [TransitRouteDetail.Stop]
    let now: Date

    @State private var rowTops: [String: CGFloat] = [:]
    @State private var portolan = PortolanStore.shared
    @Environment(\.locale) private var locale

    /// Where each row's dot centre sits below its top: the middle of the name's first line.
    static let dotCenter: CGFloat = 22
    private static let column: CGFloat = 28
    private static let space = "route-stops"

    var body: some View {
        let times = model.stopTimes
        let running = model.runningAtStops(now)
        let onRoute = model.vehiclesOnRoute(now)
        let selectedAt = onRoute.first { $0.vehicle.vehicleId == model.selectedVehicle }.map { $0.routeFraction * Double(max(stops.count - 1, 0)) }
        VStack(alignment: .leading, spacing: 0) {
            ForEach(Array(stops.enumerated()), id: \.element.stopId) { index, stop in
                row(stop, index: index, times: times, running: running, selectedAt: selectedAt)
                    .onGeometryChange(for: CGFloat.self) { $0.frame(in: .named(Self.space)).minY } action: { rowTops[stop.stopId] = $0 }
            }
        }
        .coordinateSpace(.named(Self.space))
        .overlay(alignment: .topLeading) { marker(times: times) }
        .overlay(alignment: .topLeading) { liveVehicles(onRoute) }
        .animation(.smooth, value: stops.map(\.stopId))
    }

    private var color: Color { Color(css: model.route?.routeColor?.nilIfEmpty, fallback: Color(.label)) }

    private func row(_ stop: TransitRouteDetail.Stop, index: Int, times: [String: Date], running: [String: Set<String>],
                     selectedAt: Double?) -> some View {
        let terminus = index == 0 || index == stops.count - 1
        let passed = TransitLine.isPassed(index, stops: stops, times: times, now: now, selectedAt: selectedAt)
        let before = index > 0 && TransitLine.isPassed(index - 1, stops: stops, times: times, now: now, selectedAt: selectedAt)
        let time = TransitLine.time(at: stop, in: times)
        return HStack(alignment: .top, spacing: 8) {
            VStack(alignment: .leading, spacing: 4) {
                Button { open(stop) } label: {
                    Text(verbatim: stop.stopName)
                        .font(terminus ? .body.weight(.semibold) : .body)
                        .foregroundStyle(passed ? .secondary : .primary)
                        .multilineTextAlignment(.leading)
                }
                .buttonStyle(.plain)
                let bullets = bullets(stop)
                if !bullets.isEmpty {
                    FlowLayout(spacing: 4) {
                        ForEach(bullets, id: \.route.routeId) { bullet in
                            let on = TransitLine.isRunning(bullet.route.routeId, at: stop, known: model.stopServiceKnown, runningAt: running)
                            TransitLineLink(feedId: model.feedId, routeId: bullet.route.routeId == model.routeId ? "" : bullet.route.routeId) {
                                RouteBullet(label: bullet.label, color: bullet.color, textColor: bullet.textColor, shape: bullet.shape,
                                            title: title(bullet.route, running: on))
                                    .opacity(on ? 1 : 0.4)
                                    .saturation(on ? 1 : 0.5)
                            }
                        }
                    }
                }
            }
            Spacer(minLength: 8)
            if let time {
                Text(verbatim: time.formatted(Date.FormatStyle(locale: locale).hour().minute()))
                    .font(.subheadline.monospacedDigit())
                    .fontWeight(time < now ? .regular : .medium)
                    .foregroundStyle(time < now ? .secondary : .primary)
            }
        }
        .padding(.leading, Self.column + 8)
        .padding(.vertical, 11)
        .frame(minHeight: 44, alignment: .top)
        .background(alignment: .topLeading) {
            Canvas { context, size in
                let x = Self.column / 2
                let y = Self.dotCenter
                let muted = Color(.tertiaryLabel)
                if index > 0 {
                    context.fill(Path(CGRect(x: x - 1.5, y: 0, width: 3, height: y)), with: .color(before ? muted : color))
                }
                if index < stops.count - 1 {
                    context.fill(Path(CGRect(x: x - 1.5, y: y, width: 3, height: size.height - y)), with: .color(passed ? muted : color))
                }
                let radius: CGFloat = terminus ? 5.5 : 4.5
                let dot = Path(ellipseIn: CGRect(x: x - radius, y: y - radius, width: radius * 2, height: radius * 2))
                context.fill(dot, with: .color(passed ? Color(.tertiarySystemFill) : Color(.systemBackground)))
                context.stroke(dot.strokedPath(StrokeStyle(lineWidth: 2)), with: .color(passed ? muted : color))
            }
            .accessibilityHidden(true)
        }
        .accessibilityElement(children: .contain)
    }

    /// The live vehicles on the spine, between the stops that bracket them; a tap picks one, or lets it go.
    @ViewBuilder
    private func liveVehicles(_ onRoute: [VehicleOnRoute]) -> some View {
        let centers = stops.compactMap { rowTops[$0.stopId].map { $0 + Self.dotCenter } }
        if centers.count == stops.count, centers.count >= 2 {
            ForEach(onRoute, id: \.vehicle.vehicleId) { placed in
                let selected = model.selectedVehicle == placed.vehicle.vehicleId
                let at = placed.routeFraction * Double(centers.count - 1)
                let i = min(Int(at), centers.count - 2)
                let y = centers[i] + (centers[i + 1] - centers[i]) * CGFloat(at - Double(i))
                Button { withAnimation(.smooth) { model.selectVehicle(placed.vehicle.vehicleId) } } label: {
                    RouteVehicleDot(routeType: placed.vehicle.routeType, color: placed.vehicle.routeColor, textColor: placed.vehicle.routeTextColor)
                        .padding(3)
                        .overlay { if selected { Circle().strokeBorder(Color.accentColor, lineWidth: 2) } }
                        .scaleEffect(selected ? 1.1 : 1)
                        .opacity(model.selectedVehicle == nil || selected ? 1 : 0.5)
                        .frame(width: 44, height: 44)
                        .contentShape(.circle)
                }
                .buttonStyle(.plain)
                .offset(x: Self.column / 2 - 22, y: y - 22)
                .animation(.smooth(duration: 1), value: y)
                .accessibilityLabel(Text(verbatim: VehicleLabel.spoken(placed.vehicle, now: now)))
                .accessibilityAddTraits(selected ? .isSelected : [])
            }
        }
    }

    /// The followed run where its timetable puts it, when it has no live position.
    @ViewBuilder
    private func marker(times: [String: Date]) -> some View {
        let centers = stops.compactMap { rowTops[$0.stopId].map { $0 + Self.dotCenter } }
        if centers.count == stops.count, !times.isEmpty, model.vehiclesOnRoute(now).isEmpty,
           let top = StopSpine.timetablePosition(centers: centers.map(Double.init),
                                                  times: stops.map { TransitLine.time(at: $0, in: times)?.timeIntervalSince1970 },
                                                  now: now.timeIntervalSince1970) {
            RouteVehicleDot(routeType: model.route?.routeType, color: model.route?.routeColor, textColor: model.route?.routeTextColor)
                .offset(x: Self.column / 2 - 11, y: top - 11)
                .animation(.smooth, value: top)
                .accessibilityHidden(true)
        }
    }

    private struct StopBullet {
        var route: TransitRouteDetail.TransferRoute
        var label: String
        var color: String?
        var textColor: String?
        var shape: String?
    }

    /// `stopBulletsFor`: each line curated as seen from the stop, in bullet order.
    private func bullets(_ stop: TransitRouteDetail.Stop) -> [StopBullet] {
        let resolved = stop.routes.map { route -> StopBullet in
            let type = RouteType.Value(gtfs: route.routeType)
            let curated = portolan.bullet(routeId: route.routeId, at: stop.point, routeType: type,
                                          name: route.routeShortName?.nilIfEmpty ?? route.routeLongName)
            return StopBullet(route: route,
                              label: curated?.label.nilIfEmpty ?? RouteType.bulletLabel(shortName: route.routeShortName, longName: route.routeLongName, type: type),
                              color: curated?.color ?? route.routeColor, textColor: curated?.color == nil ? route.routeTextColor : nil,
                              shape: curated?.shape)
        }
        return TransitBullets.order(resolved) { TransitBullets.Route(label: $0.label, color: $0.color, id: $0.route.routeId) }
    }

    /// The name, then whether it's a walk away and whether it's running here.
    private func title(_ route: TransitRouteDetail.TransferRoute, running: Bool) -> String {
        var parts = [route.routeLongName?.nilIfEmpty ?? route.routeShortName?.nilIfEmpty ?? route.routeId]
        if route.via == "transfer" { parts.append(t("place.transit.transfer")) }
        if !running { parts.append(t("place.transit.notRunning")) }
        return parts.joined(separator: " — ")
    }

    /// The stop's own page: Portolan's OSM join when the feed is known, else its name and point, as a complex.
    private func open(_ stop: TransitRouteDetail.Stop) {
        let osm = portolan.osm(feedOnestopId: model.feedOnestopId, stopId: stop.stopId, at: stop.point)
        Router.shared.push(PlaceRoute.stationRoute(osm: osm) ?? PlaceRoute.transitStopRoute(name: stop.stopName, lat: stop.lat, lng: stop.lng))
    }
}

/// `RouteVehicleDot.vue`'s marker: the line's colour in a white ring, with its vehicle.
struct RouteVehicleDot: View {
    let routeType: Int?
    let color: String?
    let textColor: String?
    var size: CGFloat = 22

    var body: some View {
        Image(systemName: Self.symbol(RouteType.key(RouteType.Value(gtfs: routeType))))
            .font(.system(size: size * 0.5, weight: .semibold))
            .foregroundStyle(Color(css: textColor?.nilIfEmpty, fallback: Color(.systemBackground)))
            .frame(width: size, height: size)
            .background(Color(css: color?.nilIfEmpty, fallback: Color(.label)), in: .circle)
            .overlay { Circle().strokeBorder(.white, lineWidth: 2) }
            .shadow(color: .black.opacity(0.3), radius: 2, y: 1)
    }

    static func symbol(_ key: String) -> String {
        switch key {
        case "tram": "tram.fill"
        case "subway": "tram.fill.tunnel"
        case "rail": "train.side.front.car"
        case "bus": "bus.fill"
        case "ferry": "ferry.fill"
        default: "circle.fill"
        }
    }
}
