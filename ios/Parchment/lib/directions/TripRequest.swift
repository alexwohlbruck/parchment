import Foundation
import ParchmentKit

// The web's lib/directions/trip-request.ts: the `POST /directions/` body and the key that stops a search being planned twice.

/// A stop as the request sends it, before its position decides its type.
nonisolated struct TripStop: Equatable, Sendable {
    var point: Coordinates
    var label: String
    /// The address line the router snaps onto, so a building is reached from its own street.
    var address: String?
    /// Kept only on the destination.
    var arriveBy: String?
    /// Kept only on the origin, and only when it is the current location.
    var motion: StartMotion?

    init(point: Coordinates, label: String = "", address: String? = nil, arriveBy: String? = nil, motion: StartMotion? = nil) {
        self.point = point
        self.label = label
        self.address = address
        self.arriveBy = arriveBy
        self.motion = motion
    }
}

nonisolated struct TripRequestInputs: Equatable, Sendable {
    var selectedMode: String
    var sort: String
    var excludedModes: [String]
    var routingPreferences: JSONValue
    var departureTime: String?
    var requestId: String
    /// The user's located vehicles (`locatedVehicles`, 20f).
    var availableVehicles: [JSONValue] = []

    init(selectedMode: String, sort: String = TripRequest.defaultSort, excludedModes: [String] = [],
         routingPreferences: JSONValue, departureTime: String? = nil, requestId: String = TripRequest.newId(),
         availableVehicles: [JSONValue] = []) {
        self.availableVehicles = availableVehicles
        self.selectedMode = selectedMode
        self.sort = sort
        self.excludedModes = excludedModes
        self.routingPreferences = routingPreferences
        self.departureTime = departureTime
        self.requestId = requestId
    }
}

/// The `POST /directions/` body (`TripRequest`). Nil fields are left out.
nonisolated struct TripRequestBody: Codable, Equatable, Sendable {
    nonisolated struct Stop: Codable, Equatable, Sendable {
        var location: Coordinates
        /// `origin`, `via` or `destination`.
        var type: String
        var label: String
        var address: String?
        var arriveBy: String?
        var heading: Int?
        var speed: Double?
    }

    var waypoints: [Stop]
    var selectedMode: String
    var sortPreference: String?
    var excludedModes: [String]
    var availableVehicles: [JSONValue]
    var routingPreferences: JSONValue
    var preferredDepartureTime: String?
    var requestId: String
    /// A later leg's vehicle still in hand; `.null` when none, left out on the first leg and single-leg trips.
    var heldVehicle: JSONValue?
}

nonisolated enum TripRequest {
    static let defaultSort = "balanced"

    /// The sorts a rider can pick, `balanced` (the server's own order) first.
    static let sorts = [defaultSort, "shortest", "earliest_arrival", "cheapest", "fewest_transfers", "least_walking", "greenest"]

    /// Identifies a search, so the same inputs are not planned twice.
    static func key(points: [Coordinates], mode: String, sort: String, excludedModes: [String],
                    departureTime: String?, preferences: JSONValue) -> String {
        let coords = points.map { "\(JSONText.number($0.lat)),\(JSONText.number($0.lng))" }.joined(separator: ";")
        return [coords, mode, sort, excludedModes.joined(separator: ","), departureTime ?? "", JSONText.string(preferences)]
            .joined(separator: "|")
    }

    static func body(_ stops: [TripStop], _ inputs: TripRequestInputs) -> TripRequestBody {
        let last = stops.count - 1
        let waypoints = stops.enumerated().map { i, stop in
            let motion = i == 0 ? stop.motion : nil
            return TripRequestBody.Stop(
                location: stop.point,
                type: i == 0 ? "origin" : i == last ? "destination" : "via",
                label: stop.label,
                address: stop.address?.nilIfEmpty,
                arriveBy: i == last && i > 0 ? stop.arriveBy : nil,
                heading: motion?.heading,
                speed: motion?.speed
            )
        }
        return TripRequestBody(
            waypoints: waypoints,
            selectedMode: inputs.selectedMode,
            sortPreference: inputs.sort == defaultSort ? nil : inputs.sort,
            excludedModes: inputs.excludedModes,
            availableVehicles: inputs.availableVehicles,
            routingPreferences: inputs.routingPreferences,
            preferredDepartureTime: inputs.departureTime?.nilIfEmpty,
            requestId: inputs.requestId
        )
    }

    /// `frontend-<ms>-<random>`, as the web names its requests.
    static func newId(now: Date = .now) -> String {
        let chars = Array("abcdefghijklmnopqrstuvwxyz0123456789")
        let suffix = String((0..<9).map { _ in chars.randomElement()! })
        return "frontend-\(Int64((now.timeIntervalSince1970 * 1000).rounded(.down)))-\(suffix)"
    }
}
