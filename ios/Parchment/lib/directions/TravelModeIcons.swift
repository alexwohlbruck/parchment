import Foundation
import ParchmentKit

// The web's components/directions/travel-mode-icons.ts as Lucide names, drawn through `LucideIcon`.

nonisolated enum TravelModeIcons {
    /// The mode picker's icons.
    static let modeIcons: [String: String] = [
        "multi": "Shuffle",
        "walking": "Footprints",
        "biking": "Bike",
        "transit": "Train",
        "driving": "CarFront",
        "rideshare": "CarTaxiFront",
    ]

    private static let transitRouteTypeIcons: [String: String] = [
        "rail": "TrainFront",
        "subway": "TrainFrontTunnel",
        "tram": "TramFront",
        "bus": "BusFront",
        "trolleybus": "BusFront",
        "ferry": "Ship",
        "cable_tram": "CableCar",
        "aerial_lift": "CableCar",
        "funicular": "CableCar",
        "monorail": "TrainFront",
    ]

    private static let segmentModeIcons: [String: String] = [
        "walking": "Footprints",
        "driving": "CarFront",
        "cycling": "Bike",
        "biking": "Bike",
        "bikeshare": "SquareParking",
        "transit": "TrainFront",
        "motorcycle": "CarFront",
        "truck": "Truck",
        "rideshare": "CarTaxiFront",
        "flight": "Plane",
        "unknown": "Route",
    ]

    static func modeIcon(_ mode: String) -> String {
        segmentModeIcons[mode] ?? "Footprints"
    }

    /// A transit segment's icon by its route type; any other segment's by its mode.
    static func segmentIcon(mode: String, routeType: String? = nil) -> String {
        guard mode == "transit" else { return modeIcon(mode) }
        return routeType.flatMap { transitRouteTypeIcons[$0] } ?? "TrainFront"
    }

    /// A trip type's icon: its main transit vehicle, or its mode.
    static func tripTypeIcon(_ segments: [TripTypeSegment]) -> String {
        let type = TripType.of(segments)
        guard type.iconMode == "transit" else { return modeIcon(type.iconMode) }
        return segmentIcon(mode: "transit", routeType: TripType.longestTransitSegment(segments)?.routeType)
    }
}
