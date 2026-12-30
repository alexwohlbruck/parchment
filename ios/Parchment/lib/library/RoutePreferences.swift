import Foundation
import ParchmentKit

/// What a drawn route is planned for (`RoutePreferences`), and the web's `route-preferences.ts`.
nonisolated struct RoutePreferences: Equatable, Sendable {
    var avoidHills = false
    var preferPaved = false
    /// `Road` or `Mountain`; nil is a hybrid.
    var bicycleType: String?

    init(avoidHills: Bool = false, preferPaved: Bool = false, bicycleType: String? = nil) {
        self.avoidHills = avoidHills
        self.preferPaved = preferPaved
        self.bicycleType = bicycleType
    }

    init(json: JSONValue?) {
        avoidHills = json?["avoidHills"]?.boolValue ?? false
        preferPaved = json?["preferPaved"]?.boolValue ?? false
        bicycleType = json?["bicycleType"]?.stringValue
    }

    /// The engine's routing preferences for what a route was planned for; driving takes none.
    func routing(_ mode: String) -> JSONValue {
        guard mode != RouteModes.driving else { return .object([:]) }
        var out: [String: JSONValue] = [:]
        if avoidHills { out["hills"] = .number(0) }
        if mode == RouteModes.cycling {
            if preferPaved { out["surfaceQuality"] = .number(1) }
            if let bicycleType { out["bicycleType"] = .string(bicycleType) }
        }
        return .object(out)
    }

    /// The preferences that change the route in `mode`, so switching modes doesn't carry stale ones into a save.
    func saved(_ mode: String) -> JSONValue? {
        guard mode != RouteModes.driving else { return nil }
        var out: [String: JSONValue] = [:]
        if avoidHills { out["avoidHills"] = .bool(true) }
        if mode == RouteModes.cycling {
            if preferPaved { out["preferPaved"] = .bool(true) }
            if let bicycleType { out["bicycleType"] = .string(bicycleType) }
        }
        return out.isEmpty ? nil : .object(out)
    }
}
