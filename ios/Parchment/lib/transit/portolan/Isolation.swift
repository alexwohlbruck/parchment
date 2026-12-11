import ParchmentKit

/// The web's `lib/transit/portolan/isolation.ts`, `isolation-tuning.ts`, `route-token.ts` and `routeFilterExpr`:
/// one line drawn wide on its own centreline with the rest of the network stepped back, or the whole network dimmed.
nonisolated struct IsolationView: Equatable, Sendable {
    /// The isolated route's tile token, or nil for the whole network.
    var route: String?
    var networkDimmed = false
    /// Opacity multiplier for what steps back.
    var dim: Double
    /// The hour the isolated route is judged awake at.
    var at: ServiceHour?
}

nonisolated enum Isolation {
    static let width = 2.0
    static let thin = 0.65
    static let dimLight = 0.25
    static let dimDark = 0.42

    static func dim(dark: Bool) -> Double { dark ? dimDark : dimLight }

    private static func get(_ key: String) -> JSONValue { .array([.string("get"), .string(key)]) }
    private static func op(_ name: String, _ args: JSONValue...) -> JSONValue { .array([.string(name)] + args) }

    /// `routeFilterExpr`: the feature carries exactly this token and, with an hour, that route's own slot is awake.
    /// A tile without `ridx` falls back to any route there being awake.
    static func routeFilter(_ token: String, at: ServiceHour?) -> JSONValue {
        let carries = op("in", .string(",\(token),"), op("concat", .string(","), op("coalesce", get("routes"), .string("")), .string(",")))
        guard let at else { return carries }
        let digit = Double(PortolanFilters.actsDigit(day: at.day, hour: at.hour))
        let acts = op("coalesce", get("acts"), .string(""))
        let ridx = op("concat", .string(";"), op("coalesce", get("ridx"), .string("")))
        let needle = ";\(token)="
        let found = op("index-of", .string(needle), ridx)
        let length = Double(needle.utf16.count)
        let slot = op("to-number", op("slice", ridx, op("+", found, .number(length)), op("+", found, .number(length + 2))))
        let digitAt = op("+", op("*", slot, .number(43)), .number(digit))
        let labels = JSONValue.array(PortolanFilters.hexDigits(hour: at.hour).map(JSONValue.string))
        let awake = op("match", op("slice", acts, digitAt, op("+", digitAt, .number(1))), labels, .bool(true), .bool(false))
        return op("all", carries, op("case", op("==", acts, .string("")), .bool(true),
                                     op("<", found, .number(0)), PortolanFilters.acts(day: at.day, hour: at.hour), awake))
    }

    /// A ribbon's opacity with the dim folded in per feature, since one layer carries every route in its band.
    static func opacity(_ base: JSONValue, ghost: Bool, occluded: Double, view: IsolationView) -> JSONValue {
        let shown = ghost ? op("*", base, .number(occluded)) : base
        guard let route = view.route else { return view.networkDimmed ? op("*", shown, .number(view.dim)) : shown }
        return op("*", shown, op("case", routeFilter(route, at: view.at), .number(1), .number(view.dim)))
    }

    /// A ribbon's width, boosted for the isolated route and thinned for the rest.
    static func width(_ base: JSONValue, view: IsolationView) -> JSONValue {
        guard let route = view.route else { return base }
        let boost = op("case", routeFilter(route, at: view.at), .number(width), .number(thin))
        return mapZoomOutputs(base) { op("*", $0, boost) }
    }

    /// A ribbon's offset, zeroed for the isolated route so it sits on its own centreline.
    static func offset(_ base: JSONValue?, view: IsolationView) -> JSONValue? {
        guard let route = view.route, let base else { return base }
        return mapZoomOutputs(base) { op("case", routeFilter(route, at: view.at), .number(0), $0) }
    }

    private static let stationMarkers = "portolan-station-markers"
    private static let stationLabels = "portolan-station-labels"

    /// `applyStationZoomRelax` and `applyStationScale`: a station layer's zoom gate, dot size and bullet strip, as built
    /// or, once its stops are the subject, from z0 with dots as wide as the doubled line. Nil for the other layers.
    static func narrowedSymbol(_ spec: [String: JSONValue], narrowed: Bool) -> [String: JSONValue]? {
        guard let id = spec["id"]?.stringValue, id == stationMarkers || id == stationLabels else { return nil }
        var layout: [String: JSONValue] = [:]
        if id == stationMarkers, let size = spec["layout"]?["icon-size"] {
            layout["icon-size"] = narrowed ? mapZoomOutputs(size) { op("*", $0, .number(width)) } : size
        }
        if id == stationLabels, let image = spec["layout"]?["icon-image"] {
            layout["icon-image"] = narrowed ? stepFromZero(image) : image
        }
        return ["minzoom": narrowed ? .number(0) : spec["minzoom"] ?? .number(0), "layout": .object(layout)]
    }

    /// A `step` on zoom that starts at z0: the strip shows at every zoom.
    private static func stepFromZero(_ expr: JSONValue) -> JSONValue {
        guard case .array(var items) = expr, items.first == .string("step"), items.count >= 5 else { return expr }
        items[3] = .number(0)
        return .array(items)
    }

    /// Applies `each` to every output of a top-level zoom interpolate, which can't nest inside another expression.
    /// An unrecognised shape, such as the ferry's legacy function copied from the basemap, is left alone: an unboosted
    /// ribbon beats a missing one.
    private static func mapZoomOutputs(_ base: JSONValue, _ each: (JSONValue) -> JSONValue) -> JSONValue {
        if case .number = base { return each(base) }
        guard case .array(let items) = base else { return base }
        guard items.first == .string("interpolate"), items.count >= 3 else { return base }
        var out = Array(items.prefix(3))
        var i = 3
        while i + 1 < items.count {
            out += [items[i], each(items[i + 1])]
            i += 2
        }
        return .array(out)
    }

    // MARK: Route token

    /// A ribbon vertex this close to a point, degrees, is the same station.
    private static let nearLng = 0.02
    private static let nearLat = 0.015

    struct TokenCandidate: Equatable {
        var token: String
        var exact: Bool
        var covered: Int
    }

    /// Every token on `ribbons` that could be `routeId` (itself or a feed-prefixed `fN:id`), scored by how many of
    /// `along`'s points its ribbons pass near. Each ribbon is its `routes` and its lines' vertices.
    static func candidates(_ ribbons: [(routes: String, lines: [[Coordinates]])], routeId: String, along: [Coordinates]) -> [TokenCandidate] {
        let suffix = ":\(routeId)"
        var order: [String] = []
        var exact: [String: Bool] = [:]
        var hits: [String: Int] = [:]
        for ribbon in ribbons {
            for token in ribbon.routes.split(separator: ",").map(String.init) where token == routeId || token.hasSuffix(suffix) {
                if exact[token] == nil {
                    exact[token] = token == routeId
                    order.append(token)
                }
                hits[token, default: 0] += covered(ribbon.lines, along)
            }
        }
        return order.map { TokenCandidate(token: $0, exact: exact[$0] ?? false, covered: hits[$0] ?? 0) }
    }

    private static func covered(_ lines: [[Coordinates]], _ points: [Coordinates]) -> Int {
        points.count { p in lines.contains { $0.contains { abs($0.lng - p.lng) < nearLng && abs($0.lat - p.lat) < nearLat } } }
    }

    /// `pickRouteToken`: the only candidate, else the one covering most points (an exact id, then the lowest token,
    /// breaking ties); nil when several are left and none covers anything.
    static func pick(_ candidates: [TokenCandidate]) -> String? {
        guard let first = candidates.first else { return nil }
        if candidates.count == 1 { return first.token }
        guard candidates.contains(where: { $0.covered > 0 }) else { return nil }
        return candidates.dropFirst().reduce(first) { best, c in
            let better = c.covered != best.covered ? c.covered > best.covered : c.exact != best.exact ? c.exact : c.token < best.token
            return better ? c : best
        }.token
    }
}
