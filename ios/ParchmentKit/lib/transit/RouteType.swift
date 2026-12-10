import Foundation

/// `route-type.ts` and `portolan-class.ts`: what a GTFS `route_type` (or the planner's name for one) is called.
public nonisolated enum RouteType {
    /// A route's type as a GTFS number or as the trip planner names it.
    public enum Value: Equatable, Sendable {
        case gtfs(Int)
        case planner(String)

        public init?(gtfs: Int?) { guard let gtfs else { return nil }; self = .gtfs(gtfs) }
        public init?(planner: String?) { guard let planner else { return nil }; self = .planner(planner) }
    }

    private static let keyByPlannerType = [
        "tram": "tram", "subway": "subway", "rail": "rail", "bus": "bus", "ferry": "ferry", "cable_tram": "tram",
        "aerial_lift": "tram", "funicular": "tram", "trolleybus": "bus", "monorail": "rail",
    ]

    /// GTFS route_type number, basic or extended, as the trip planner names it.
    public static func plannerType(_ type: Int) -> String {
        switch type {
        case 0, 900..<1000: "tram"
        case 1, 400..<500: "subway"
        case 2, 100..<200: "rail"
        case 4, 1000, 1200: "ferry"
        case 5: "cable_tram"
        case 6, 1300..<1400: "aerial_lift"
        case 7, 1400: "funicular"
        case 11, 800: "trolleybus"
        case 12, 405: "monorail"
        default: "bus"
        }
    }

    /// The `place.transit.vehicleType.*` key naming the mode.
    public static func key(_ type: Value?) -> String {
        switch type {
        case nil: return "vehicle"
        case .planner(let name): return keyByPlannerType[name] ?? "vehicle"
        case .gtfs(let n):
            switch n {
            case 0, 900: return "tram"
            case 1, 400...405: return "subway"
            case 2, 12, 100...117: return "rail"
            case 4, 1000, 1200: return "ferry"
            case 3, 11, 700...800: return "bus"
            case 5, 6, 7: return "tram"
            default: return "vehicle"
            }
        }
    }

    private static let maxBulletLabel = 6

    /// The short name; else a bullet-sized long name; else the mode's singular word, capitalised.
    public static func bulletLabel(shortName: String?, longName: String?, type: Value?,
                            translate: (String) -> String = { t($0, count: 1) }) -> String {
        if let short = shortName?.trimmingCharacters(in: .whitespaces), !short.isEmpty { return short }
        if let long = longName?.trimmingCharacters(in: .whitespaces), !long.isEmpty, long.count <= maxBulletLabel { return long }
        let mode = translate("place.transit.vehicleType.\(key(type))")
        return mode.prefix(1).uppercased() + mode.dropFirst()
    }

    private static let plannerClasses = [
        "tram": "tram", "subway": "metro", "rail": "regional", "bus": "bus", "trolleybus": "bus", "ferry": "ferry",
        "cable_tram": "cable", "aerial_lift": "aerial", "funicular": "funicular", "monorail": "monorail",
    ]

    /// The class Portolan files a type under (`mode.Of`); nil for one it calls unknown.
    public static func portolanClass(_ type: Value?) -> String? {
        switch type {
        case nil: return nil
        case .planner(let name): return plannerClasses[name]
        case .gtfs(let n):
            switch n {
            case 0: return "tram"
            case 1: return "metro"
            case 2: return "regional"
            case 3, 11: return "bus"
            case 4: return "ferry"
            case 5: return "cable"
            case 6: return "aerial"
            case 7: return "funicular"
            case 12, 405: return "monorail"
            case 100..<300: return "regional"
            case 400..<500: return "metro"
            case 700..<900: return "bus"
            case 900..<1000: return "tram"
            case 1000..<1300: return "ferry"
            case 1300..<1400: return "aerial"
            case 1400..<1500: return "funicular"
            case 1700..<1800: return "cable"
            default: return nil
            }
        }
    }
}
