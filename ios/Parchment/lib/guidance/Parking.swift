import Foundation
import ParchmentKit

// The web's `lib/guidance/parking.ts`, with the server's `lib/directions/parking-access.ts` it imports.

nonisolated enum ParkedVehicle: String, CaseIterable, Codable, Equatable, Sendable {
    case car, bike
}

nonisolated struct VehicleParking: Equatable, Sendable {
    var presetId: String
    /// Close enough to the door that it's time to think about where to leave it.
    var offerMeters: Double
    /// How far from the destination a spot is still worth walking from.
    var searchMeters: Double
    var rideMode: String
}

nonisolated enum ParkingKind: String, Equatable, Sendable {
    case aisle, garage, underground, street, lot, rack, lockers, shelter
}

nonisolated struct ParkingOption: Equatable, Sendable, Identifiable {
    var id: String
    var name: String?
    var address: String?
    var kind: ParkingKind
    var location: Coordinates
    var walkSeconds: Double
    var paid: Bool?
    /// Place category, for the map badge.
    var category: String
}

nonisolated struct ParkingDestination: Equatable, Sendable {
    var location: Coordinates
    var label: String?
    var vehicle: ParkedVehicle
}

nonisolated extension ParkedVehicle {
    var parking: VehicleParking {
        switch self {
        case .car: VehicleParking(presetId: "amenity/parking", offerMeters: 1500, searchMeters: 600, rideMode: "driving")
        case .bike: VehicleParking(presetId: "amenity/bicycle_parking", offerMeters: 500, searchMeters: 300, rideMode: "cycling")
        }
    }
}

nonisolated enum Parking {
    private static let maxOptions = 6
    /// Streets add this much to the straight line between a lot and the door.
    private static let walkDetour = 1.3
    /// OSM access values that mean the public can't just park there.
    private static let notPublic: Set<String> = [
        "private", "no", "permit", "permit_holders", "residents", "resident",
        "employees", "staff", "military", "agricultural", "forestry", "delivery",
    ]

    static func isPublicParking(_ tags: [String: String]?) -> Bool {
        ["access", "vehicle", "motor_vehicle", "motorcar"].allSatisfy { key in
            !notPublic.contains(tags?[key]?.lowercased() ?? "")
        }
    }

    static func kind(_ tags: [String: String]?) -> ParkingKind {
        if let tags, tags["amenity"] == "bicycle_parking" { return bikeParkingKind(tags) }
        if tags?["highway"] == "service", tags?["service"] == "parking_aisle" { return .aisle }
        switch tags?["parking"] {
        case "multi-storey", "rooftop": return .garage
        case "underground": return .underground
        case "street_side", "lane", "on_kerb", "half_on_kerb": return .street
        default: return .lot
        }
    }

    private static func bikeParkingKind(_ tags: [String: String]) -> ParkingKind {
        switch tags["bicycle_parking"] {
        case "lockers": .lockers
        case "shed", "building": .shelter
        default: tags["covered"] == "yes" ? .shelter : .rack
        }
    }

    /// The vehicle a rider would park at the end of `segment`, if it's theirs to leave anywhere.
    static func parkedVehicle(_ segment: TimelineSegment?) -> ParkedVehicle? {
        guard let segment else { return nil }
        if segment.mode == "driving" { return .car }
        if segment.mode == "cycling" || segment.mode == "biking", segment.ownership != "shared" { return .bike }
        return nil
    }

    private static func paid(_ tags: [String: String]?) -> Bool? {
        switch tags?["fee"] {
        case "yes": true
        case "no": false
        default: nil
        }
    }

    /// Public spots within walking distance of `destination`, shortest walk first.
    static func options(_ places: [Place], destination: Coordinates, vehicle: ParkedVehicle = .car) -> [ParkingOption] {
        let walkSpeed = ModeProfile.of("walking").baseSpeed
        let options = places.compactMap { place -> ParkingOption? in
            guard let center = place.geometry?.value.center, isPublicParking(place.tags) else { return nil }
            let meters = Geodesy.distanceMeters(center, destination)
            guard meters <= vehicle.parking.searchMeters else { return nil }
            return ParkingOption(
                id: place.id,
                name: place.name?.value.nilIfEmpty ?? place.tags?["operator"]?.nilIfEmpty,
                address: place.address?.value.street1?.nilIfEmpty,
                kind: kind(place.tags),
                location: center,
                walkSeconds: meters * walkDetour / walkSpeed,
                paid: paid(place.tags),
                category: place.icon?.category ?? "default"
            )
        }
        return Array(options.sorted { $0.walkSeconds < $1.walkSeconds }.prefix(maxOptions))
    }

    /// Where the walk from a spot should lead, while riding segment `index`: the end of the walk that already follows
    /// it, or the ride's own end.
    static func destination(_ segments: [TimelineSegment], index: Int) -> ParkingDestination? {
        guard segments.indices.contains(index), let vehicle = parkedVehicle(segments[index]) else { return nil }
        let ride = segments[index]
        let next = segments.indices.contains(index + 1) ? segments[index + 1] : nil
        let target = next?.mode == "walking" ? next! : ride
        guard let location = endLocation(target) ?? target.geometry.last else { return nil }
        return ParkingDestination(location: location, label: target.end?["label"]?.stringValue, vehicle: vehicle)
    }

    /// Whether to offer parking unprompted: the ride ends at the door, and the door is near.
    static func offersParking(_ segments: [TimelineSegment], index: Int, metersLeft: Double) -> Bool {
        guard segments.indices.contains(index), let vehicle = parkedVehicle(segments[index]) else { return false }
        return index == segments.count - 1 && metersLeft <= vehicle.parking.offerMeters
    }

    private static func endLocation(_ segment: TimelineSegment) -> Coordinates? {
        guard let lat = segment.end?["location"]?["lat"]?.numberValue, let lng = segment.end?["location"]?["lng"]?.numberValue else { return nil }
        return Coordinates(lat: lat, lng: lng)
    }
}
