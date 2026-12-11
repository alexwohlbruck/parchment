import Foundation
import ParchmentKit

// The parts of a segment the trip page reads, decoded from its raw object: server/src/types/unified-routing.types.ts
// `RouteInstruction`, `RouteEdgeSegment` and `RouteHazard`, and trip.types.ts `SharedMobilityDetails` and `TransitDetails`.

nonisolated struct RouteInstruction: Equatable, Sendable {
    var type: String
    var text: String
    var coordinate: Coordinates?
    /// Metres to the next instruction.
    var distance: Double = 0
    var streetName: String?
    var streetRef: String?
    var modifier: String?
    var exitNumber: Int?
}

nonisolated struct RouteEdgeSegment: Equatable, Sendable {
    var startDistance: Double
    var endDistance: Double
    var surface: String?
    var roadClass: String?
    var cycleway: String?
    var cycleLane: String?
    var averageSlope: Double?
    var bikePriority: Double?
    var bikeSuitability: Double?
    var bikeFacility: String?
    var getOffBike: Bool?
}

nonisolated struct RouteHazard: Equatable, Sendable {
    var kind: String
    /// `low`, `medium` or `high`.
    var severity: String
    var startDistance: Double
    var endDistance: Double?
    var coordinate: Coordinates?
}

nonisolated extension RouteHazard {
    init?(json o: [String: JSONValue]) {
        guard let kind = o["kind"]?.stringValue?.nilIfEmpty else { return nil }
        let coordinate = o["coordinate"].flatMap { c in
            c["lat"]?.numberValue.flatMap { lat in c["lng"]?.numberValue.map { Coordinates(lat: lat, lng: $0) } }
        }
        self.init(kind: kind, severity: o["severity"]?.stringValue?.nilIfEmpty ?? "medium", startDistance: o["startDistance"]?.numberValue ?? 0,
                  endDistance: o["endDistance"]?.numberValue, coordinate: coordinate)
    }
}

nonisolated struct RentalPricing: Equatable, Sendable {
    var currency: String
    var unlockPrice: Double
    var perMinuteRate: Double
    var estimatedCost: Double
}

nonisolated struct SharedMobility: Equatable, Sendable {
    var provider: String
    var stationName: String?
    var toStationName: String?
    var vehicleType: String?
    var propulsionType: String?
    var availableVehicles: Int?
    var unlockUri: String?
    var pricing: RentalPricing?
}

nonisolated struct TransitStop: Equatable, Sendable {
    var name: String
    var platformCode: String?
    var arrivalTime: Date?
    var departureTime: Date?
}

nonisolated struct TransitAlert: Equatable, Sendable {
    var severity: String?
    var headerText: String?
    var descriptionText: String?
}

nonisolated struct RouteOption: Equatable, Sendable {
    var shortName: String?
    var color: String?
    var textColor: String?
    var shape: String?
}

/// Where a segment ends, with the place there when the planner knows it.
nonisolated struct SegmentEnd: Equatable, Sendable {
    var location: Coordinates?
    var label: String?
    var place: Place?
}

/// One segment as the trip page reads it.
nonisolated struct LegDetail: Equatable, Sendable {
    var instructions: [RouteInstruction] = []
    var edges: [RouteEdgeSegment] = []
    var hazards: [RouteHazard] = []
    /// Elevation per geometry vertex, where known.
    var elevations: [Double?] = []
    var totalElevationGain: Double?
    var vehicleName: String?
    var startLabel: String?
    var end: SegmentEnd?
    var carryingVehicle = false
    var shared: SharedMobility?
    var departureStop: TransitStop?
    var arrivalStop: TransitStop?
    var intermediateStops: [TransitStop] = []
    var routeOptions: [RouteOption] = []
    var tripShortName: String?
    var agencyName: String?
    var alerts: [TransitAlert] = []
}

nonisolated extension LegDetail {
    /// Decodes the segment's raw object, which holds the planner's fields whether it came from a plan or a stored trip.
    init(_ segment: TimelineSegment) {
        let raw = segment.raw
        let td = segment.transitDetails?.objectValue
        let end = segment.end?.objectValue ?? raw.obj("end")
        self.init(
            instructions: raw.objects("instructions").map(Self.instruction),
            edges: raw.objects("edgeSegments").map(Self.edge),
            hazards: raw.objects("hazards").compactMap(RouteHazard.init(json:)),
            elevations: (raw["geometry"]?.arrayValue ?? []).map { $0["elevation"]?.numberValue },
            totalElevationGain: raw.num("totalElevationGain"),
            vehicleName: raw.obj("vehicle")?.str("name"),
            startLabel: raw.obj("start")?.str("label"),
            end: end.map { SegmentEnd(location: Self.point($0["location"]), label: $0.str("label"),
                                      place: $0["place"]?.decode(Place.self)) },
            carryingVehicle: raw["carryingVehicle"]?.boolValue == true,
            shared: segment.sharedMobilityDetails?.objectValue.map(Self.shared),
            departureStop: Self.stop(td?.obj("departureStop")),
            arrivalStop: Self.stop(td?.obj("arrivalStop")),
            intermediateStops: Array((td?.objects("stops") ?? []).dropFirst().dropLast()).compactMap(Self.stop),
            routeOptions: (td?.objects("routeOptions") ?? []).map {
                RouteOption(shortName: $0.str("shortName"), color: $0.str("color"), textColor: $0.str("textColor"), shape: $0.str("shape"))
            },
            tripShortName: td?.obj("trip")?.str("shortName"),
            agencyName: td?.obj("route")?.obj("agency")?.str("name"),
            alerts: (td?.objects("alerts") ?? []).map {
                TransitAlert(severity: $0.str("severity"), headerText: $0.str("headerText"), descriptionText: $0.str("descriptionText"))
            }
        )
    }

    private static func point(_ value: JSONValue?) -> Coordinates? {
        guard let lat = value?["lat"]?.numberValue, let lng = value?["lng"]?.numberValue else { return nil }
        return Coordinates(lat: lat, lng: lng)
    }

    private static func instruction(_ o: [String: JSONValue]) -> RouteInstruction {
        RouteInstruction(type: o.str("type") ?? "continue", text: o.str("text") ?? "", coordinate: point(o["coordinate"]),
                         distance: o.num("distance") ?? 0, streetName: o.str("streetName"), streetRef: o.str("streetRef"),
                         modifier: o.str("modifier"), exitNumber: o.num("exitNumber").map { Int($0) })
    }

    private static func edge(_ o: [String: JSONValue]) -> RouteEdgeSegment {
        RouteEdgeSegment(startDistance: o.num("startDistance") ?? 0, endDistance: o.num("endDistance") ?? 0, surface: o.str("surface"),
                         roadClass: o.str("roadClass"), cycleway: o.str("cycleway"), cycleLane: o.str("cycleLane"),
                         averageSlope: o.num("averageSlope"), bikePriority: o.num("bikePriority"),
                         bikeSuitability: o.num("bikeSuitability"), bikeFacility: o.str("bikeFacility"), getOffBike: o["getOffBike"]?.boolValue)
    }

    private static func shared(_ o: [String: JSONValue]) -> SharedMobility {
        SharedMobility(
            provider: o.str("provider") ?? "", stationName: o.str("stationName"), toStationName: o.str("toStationName"),
            vehicleType: o.str("vehicleType"), propulsionType: o.str("propulsionType"),
            availableVehicles: o.num("availableVehicles").map { Int($0) }, unlockUri: o.str("unlockUri"),
            pricing: o.obj("pricing").map {
                RentalPricing(currency: $0.str("currency") ?? "USD", unlockPrice: $0.num("unlockPrice") ?? 0,
                              perMinuteRate: $0.num("perMinuteRate") ?? 0, estimatedCost: $0.num("estimatedCost") ?? 0)
            }
        )
    }

    private static func stop(_ o: [String: JSONValue]?) -> TransitStop? {
        guard let o, let name = o.str("name") else { return nil }
        return TransitStop(name: name, platformCode: o.str("platformCode"), arrivalTime: o.str("arrivalTime").flatMap(ISODate.parse),
                           departureTime: o.str("departureTime").flatMap(ISODate.parse))
    }
}

private extension Dictionary where Key == String, Value == JSONValue {
    nonisolated func obj(_ key: String) -> [String: JSONValue]? { self[key]?.objectValue }
    nonisolated func str(_ key: String) -> String? { self[key]?.stringValue?.nilIfEmpty }
    nonisolated func num(_ key: String) -> Double? { self[key]?.numberValue }
    nonisolated func objects(_ key: String) -> [[String: JSONValue]] { (self[key]?.arrayValue ?? []).compactMap(\.objectValue) }
}
