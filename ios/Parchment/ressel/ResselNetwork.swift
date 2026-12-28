import ParchmentKit
import Ressel
import UIKit

/// The whole transit network on Ressel, which fetches and draws it itself; the rules are those of `TransitNetworkLayers`.
final class ResselNetwork {
    /// How long a line or leg may go unclaimed by the tiles before it is drawn from its own data.
    private static let patience: Duration = .milliseconds(2500)

    private let route: TransitRouteStore
    private var state = TransitNetworkState()
    private var map: ResselMap?
    private var opened: String?
    private var told: [String: String] = [:]
    /// The tiles' names for the open line and for each focused leg, once found.
    private var token: String?
    private var legTokens: [Int: [String]] = [:]
    /// The tiles have had their chance to claim the line or legs, so the unclaimed ones are drawn.
    private var waited = false
    private var waiting: Task<Void, Never>?
    private var asking = false

    init(route: TransitRouteStore) { self.route = route }

    func show(_ state: TransitNetworkState, on map: ResselMap) {
        self.map = map
        let old = self.state
        self.state = state
        route.setDrawnByNetwork(state.enabled && state.isolate != nil)
        guard state.enabled else {
            if opened != nil { map.openTransit(address: "") }
            opened = nil
            told = [:]
            return forget()
        }
        let address = PortolanService.proxyBase()
        let isNew = opened != address
        if isNew {
            map.openTransit(address: address)
            opened = address
            told = [:]
        }
        if isNew || state.isolate?.routeId != old.isolate?.routeId || state.tripLegs.map(\.routeIds) != old.tripLegs.map(\.routeIds)
            || (state.trip == .dimmed) != (old.trip == .dimmed) {
            forget()
            wait()
        }
        tell()
    }

    /// The map has all its tiles, so they can say now what they call a line.
    func settled() {
        guard opened != nil, !asking, let map else { return }
        var asked: [(leg: Int?, json: String)] = []
        if let isolate = state.isolate, token == nil { asked.append((nil, Self.question(isolate.routeId, isolate.probes))) }
        if isTripDimmed {
            for (index, leg) in state.tripLegs.enumerated() where legTokens[index] == nil {
                asked += leg.routeIds.map { (index, Self.question($0, leg.probes)) }
            }
        }
        guard !asked.isEmpty else { return }
        asking = true
        let before = state
        let questions = asked.map(\.json)
        Task { [weak self, asked] in
            // Each answer takes up to a frame, which is too long for the main thread.
            let answers = await Task.detached { questions.map { map.transitToken(route: $0) } }.value
            guard let self else { return }
            asking = false
            guard opened != nil, state.isolate == before.isolate, state.tripLegs == before.tripLegs, state.trip == before.trip else { return settled() }
            for (question, answer) in zip(asked, answers) where !answer.isEmpty {
                if let leg = question.leg { legTokens[leg, default: []].append(answer) } else { token = answer }
            }
            tell()
        }
    }

    func close() {
        waiting?.cancel()
        route.setDrawnByNetwork(false)
        map = nil
    }

    /// Opens the station or line under a tap; false when neither is there.
    func open(_ hits: [ResselWords.Hit]) -> Bool {
        guard state.enabled else { return false }
        for hit in hits {
            var props: StationSymbols.Props = hit.properties ?? [:]
            if hit.kind == "station" {
                if let osm = hit.osm { props["osm"] = "\(osm.type)/\(osm.id)" }
                guard let path = StationSymbols.stopPath(props) else { continue }
                Router.shared.open(path)
                return true
            }
            guard hit.kind == "line" else { continue }
            props["_feed"] = props["feed"]
            props["route"] = props["token"] ?? props["route"]
            guard let ref = PortolanRouteRef(props, lng: hit.at.lon, lat: hit.at.lat) else { continue }
            UISelectionFeedbackGenerator().selectionChanged()
            Task {
                guard let line = await TransitRoutesService.resolveRoute(ref) else { return }
                Router.shared.push(.transitRoute(feedId: line.feedId, routeId: line.routeId))
            }
            return true
        }
        return false
    }

    // MARK: Telling the map

    private var isTripDimmed: Bool { state.trip == .dimmed && !state.tripLegs.isEmpty }

    private func forget() {
        waiting?.cancel()
        token = nil
        legTokens = [:]
        waited = false
    }

    private func wait() {
        guard state.isolate != nil || isTripDimmed else { return }
        waiting = Task { [weak self] in
            try? await Task.sleep(for: Self.patience)
            guard let self, !Task.isCancelled else { return }
            waited = true
            tell()
        }
    }

    private func tell() {
        guard let map, opened != nil else { return }
        tell("drawn", drawn) { map.drawTransit(routes: $0) }
        tell("focus", focus) { map.focusTransit(what: $0) }
        tell("view", view) { map.showTransit(what: $0) }
    }

    private func tell(_ part: String, _ wish: Any?, _ say: (String) -> Void) {
        let text = wish.map(ResselDrawing.json) ?? ""
        guard told[part] ?? "" != text else { return }
        told[part] = text
        say(text)
    }

    private var view: [String: Any] {
        let classes = TransitClassGroup.classVisibility(Dictionary(uniqueKeysWithValues: TransitClassGroup.allCases.map { ($0, true) })).keys
        let legs = legTokens.sorted { $0.key < $1.key }.compactMap { index, routes -> [String: Any]? in
            guard state.tripLegs.indices.contains(index) else { return nil }
            return ["routes": routes, "stops": state.tripLegs[index].drawn.stops.map { Self.place($0.point) }]
        }
        let isFaint = state.trip == .dimmed || state.isolate != nil && token == nil
        return [
            "visible": state.trip != .hidden, "network": isFaint ? "faint" : "full",
            "modes": Dictionary(uniqueKeysWithValues: classes.map { ($0, !state.classesOff.contains($0)) }),
            "at": Self.hour(state.at), "now": Self.hour(state.fadeAt), "legs": legs.isEmpty ? NSNull() : legs as Any,
            "boards": state.stopService.map { $0.mapValues { $0.sorted() } } ?? NSNull() as Any,
        ]
    }

    private var focus: [String: Any]? {
        guard let isolate = state.isolate, let token else { return nil }
        let stops = isolate.drawn.stops.map { Self.place($0.point) }
        return stops.isEmpty ? ["route": token] : ["route": token, "stops": stops]
    }

    /// What no tile has.
    private var drawn: [[String: Any]] {
        guard waited else { return [] }
        var routes: [DrawnRoute] = []
        if let isolate = state.isolate {
            if token == nil { routes = [isolate.drawn] }
        } else if isTripDimmed {
            routes = state.tripLegs.enumerated().filter { legTokens[$0.offset] == nil && $0.element.drawn.stops.count >= 2 }.map(\.element.drawn)
        }
        return DrawnRoutes.drawable(routes).map { route in
            var words: [String: Any] = ["color": "#\(DrawnRoutes.hex(route.color))", "stops": route.stops.map { stop in
                ["name": stop.name, "at": Self.place(stop.point), "lines": stop.bullets.map { bullet in
                    var line = ["label": bullet.label, "color": "#\(DrawnRoutes.hex(bullet.color))"]
                    line["shape"] = bullet.shape
                    return line
                }] as [String: Any]
            }]
            words["path"] = route.coordinates
            return words
        }
    }

    private static func question(_ route: String, _ probes: [Coordinates]) -> String {
        ResselDrawing.json(["route": route, "along": probes.map(place)] as [String: Any])
    }

    private static func place(_ point: Coordinates) -> [Double] { [point.lng, point.lat] }

    private static func hour(_ hour: ServiceHour?) -> Any {
        hour.map { ["day": $0.day, "hour": $0.hour] } ?? NSNull() as Any
    }
}
