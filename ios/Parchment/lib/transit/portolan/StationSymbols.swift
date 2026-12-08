import Foundation

/// When the network is judged: a Monday-first day and an hour; nil stands for every service.
nonisolated struct ServiceHour: Equatable, Sendable {
    var day: Int
    var hour: Int
}

extension ServiceHour {
    init(date: Date, calendar: Calendar = .current) {
        self.init(day: MapTime.weekdayIndex(date, calendar: calendar), hour: calendar.component(.hour, from: date))
    }
}

/// Station symbols of the web's `lib/transit/portolan/station-symbols.ts` and `expressions.ts`, network view only.
nonisolated enum StationSymbols {
    /// A tile symbol's properties, as read off the source.
    typealias Props = [String: Any]

    static let dimSuffix = "~"
    private static let breakable: Set<UInt16> = [0x0a, 0x20, 0x26, 0x29, 0x2b, 0x2d, 0x2f, 0xad, 0xb7, 0x200b, 0x2010, 0x2013, 0x2027]
    private static let maxRows = 4

    private static func text(_ p: Props, _ key: String) -> String {
        guard let value = p[key], !(value is NSNull) else { return "" }
        return value as? String ?? "\(value)"
    }

    private static func number(_ p: Props, _ key: String) -> Double? {
        (p[key] as? NSNumber)?.doubleValue ?? Double(text(p, key))
    }

    private static func list(_ p: Props, _ key: String, _ separator: String = ",") -> [String] {
        text(p, key).components(separatedBy: separator)
    }

    static func routes(_ p: Props) -> [String] { list(p, "routes").filter { !$0.isEmpty } }

    /// Whether route `i` is in a class that's on and, with a time, awake then; a malformed mask counts as awake.
    private static func running(_ i: Int, modes: [String], acts: [String], at: ServiceHour?, classesOff: Set<String>) -> Bool {
        if i < modes.count, classesOff.contains(modes[i]) { return false }
        guard let at, i < acts.count, acts[i].count == 42 else { return true }
        return PortolanFilters.maskActive(acts[i], day: at.day, hour: at.hour)
    }

    /// `stationVisible`: any of its routes still running.
    static func visible(_ p: Props, at: ServiceHour?, classesOff: Set<String>) -> Bool {
        let routes = Self.routes(p)
        guard !routes.isEmpty else { return true }
        let modes = list(p, "modes"), acts = list(p, "acts", ";")
        return routes.indices.contains { running($0, modes: modes, acts: acts, at: at, classesOff: classesOff) }
    }

    /// `activeRouteIdx`: the routes still shown, or nil when none is filtered out.
    static func activeRoutes(_ p: Props, at: ServiceHour?, classesOff: Set<String>) -> [Int]? {
        let routes = Self.routes(p)
        guard !routes.isEmpty, at != nil || !classesOff.isEmpty else { return nil }
        let modes = list(p, "modes"), acts = list(p, "acts", ";")
        let idx = routes.indices.filter { running($0, modes: modes, acts: acts, at: at, classesOff: classesOff) }
        return idx.count == routes.count ? nil : idx
    }

    static func bulletId(label: String, hex: String, shape: String = "") -> String {
        "blt-\(hex.isEmpty ? "888888" : hex)-\(shape)-\(label)"
    }

    /// `bulletIdsOf`: one bullet per distinct label and colour, for classes where a bullet means something.
    static func bulletIds(_ p: Props, notRunning: ((Int) -> Bool)? = nil) -> [String] {
        let labels = list(p, "labels"), colors = list(p, "route_colors"), modes = list(p, "modes"), shapes = list(p, "shapes")
        let field = { (values: [String], i: Int) in i < values.count ? values[i] : "" }
        var out: [String] = []
        var dim: [String: Bool] = [:]
        for (i, label) in labels.enumerated() {
            guard !label.isEmpty, label.utf16.count <= 8, !["regional", "bus"].contains(field(modes, i)) else { continue }
            if label.count >= 2, label.hasSuffix("X"), labels.contains(String(label.dropLast())) { continue }
            let id = bulletId(label: label, hex: field(colors, i), shape: field(shapes, i))
            let off = notRunning?(i) ?? false
            if dim[id] != nil {
                if !off { dim[id] = false }
                continue
            }
            out.append(id)
            dim[id] = off
        }
        return out.map { dim[$0] == true ? $0 + dimSuffix : $0 }
    }

    /// `prepareSymbol`: a marker's icon, and for anything that letters a name its bullet strip and wrap count, with
    /// the routes not running at `at` faded rather than dropped.
    static func prepare(_ p: Props, at: ServiceHour?, classesOff: Set<String>, rows: (String) -> Int) -> Props {
        var out = p
        if p["ftype"] as? String == "marker" {
            let dots = text(p, "dots")
            out["icon"] = dots.isEmpty ? "pill-\(number(p, "span_px").map(JSONText.number) ?? "0")" : "dots-\(dots)"
            if (number(p, "nmarkers") ?? 0) <= 1 { return out }
        }
        let awake = activeRoutes(p, at: at, classesOff: classesOff).map { Set($0) }
        let notRunning: ((Int) -> Bool)? = awake.map { set in { i in !set.contains(i) } }
        let ids = bulletIds(p, notRunning: notRunning)
        if !ids.isEmpty { out["brow"] = "row-" + ids.joined(separator: "|") }
        out["nrows"] = rows(text(p, "name"))
        return out
    }

    /// `shownSymbols` for the whole network: the stations still running a shown class, their bullets prepared, each
    /// kept with its key. Bullets fade by `fadeAt` even when `at` is nil, as the web judges them by now under Full service.
    static func shown<Key>(_ symbols: [(Key, Props)], at: ServiceHour?, fadeAt: ServiceHour?, classesOff: Set<String>,
                           rows: (String) -> Int) -> [(Key, Props)] {
        let filtered = at != nil || !classesOff.isEmpty
        return symbols
            .filter { !filtered || visible($0.1, at: at, classesOff: classesOff) }
            .map { ($0.0, prepare($0.1, at: fadeAt, classesOff: classesOff, rows: rows)) }
    }

    /// `stopTargetFor` as a path: the OSM station, else its first Transitland stop, always as the whole complex.
    static func stopPath(_ p: Props) -> String? {
        let osm = text(p, "osm")
        if let slash = osm.firstIndex(of: "/"), slash > osm.startIndex, osm.index(after: slash) < osm.endIndex {
            return "/place/\(osm[..<slash])/\(osm[osm.index(after: slash)...])?complex=1"
        }
        let pair = list(p, "gtfs_ids", ";").first { id in
            guard let colon = id.firstIndex(of: ":") else { return false }
            return colon > id.startIndex && id.index(after: colon) < id.endIndex
        }
        return pair.map { "/place/provider/transitland/\($0)?complex=1" }
    }

    /// `estRows`: how many rows the engine shapes a name into at `text-max-width` 10 em, from `advance`, the name's
    /// width at a 100 px em in the label font. Only a decisive overrun wraps, the web's 12 % slack.
    static func estRows(_ name: String, advance: (String) -> Double) -> Int {
        let text = name.trimmingCharacters(in: .whitespacesAndNewlines)
        guard !text.isEmpty else { return 1 }
        let units = Array(text.utf16)
        let breaks = units.indices.dropLast().count(where: { breakable.contains(units[$0]) || units[$0 + 1] == 0x28 })
        let rows = Int((advance(text) / (10 * 100 * 1.12)).rounded(.up))
        return max(1, min(maxRows, rows, breaks + 1))
    }
}

/// `symbolKey` dedup across cached zoom levels: the engine returns the parent zoom's tiles too, and each zoom
/// quantises a symbol's point differently, so copies land up to a metre apart rather than on it.
nonisolated final class SymbolDedup {
    private let tolerance: Double
    private var seen: [String: [(lng: Double, lat: Double)]] = [:]

    init(tolerance: Double = 2e-5) { self.tolerance = tolerance }

    /// False when the same symbol was already added within the tolerance.
    func add(_ identity: String, lng: Double, lat: Double) -> Bool {
        let points = seen[identity, default: []]
        if points.contains(where: { abs($0.lng - lng) < tolerance && abs($0.lat - lat) < tolerance }) { return false }
        seen[identity, default: []].append((lng, lat))
        return true
    }
}
