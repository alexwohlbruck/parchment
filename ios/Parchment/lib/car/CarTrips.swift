import Foundation
import ParchmentKit

/// CarPlay and Android Auto guide drives alone. A phone trip with any other part is offered again as a drive to the
/// same place, never guided in pieces.
nonisolated enum CarTrips {
    /// Every part of the trip by car.
    static func isCarTrip(_ segments: [TimelineSegment]) -> Bool {
        !segments.isEmpty && segments.allSatisfy { TravelMode.canonical($0.mode) == "driving" }
    }

    /// Continue guiding to a parking stop chosen mid-drive. The phone takes
    /// over at the walk, without the car offering to replan it as a drive.
    static func parkingHandoff(_ segments: [TimelineSegment]) -> Bool {
        guard let walk = segments.last, walk.mode == "walking", walk.raw["walkFromParking"]?.boolValue == true else { return false }
        return segments.count == 1 || isCarTrip(Array(segments.dropLast()))
    }

    static func guides(_ segments: [TimelineSegment], at index: Int) -> Bool {
        isCarTrip(segments) || (index < segments.count - 1 && parkingHandoff(segments))
    }

    /// Where the phone's trip came from: guidance under way, or a plan on show (route options or a step preview).
    enum Source: String, Sendable { case guidance, plan }

    struct PhoneTrip: Equatable, Sendable {
        var source: Source
        var segments: [TimelineSegment]
    }

    /// Driving directions to offer in place of the phone's trip; `key` names it, so a dismissal sticks.
    struct Offer: Equatable, Sendable {
        var key: String
        var place: CarPlace
    }

    /// The phone's trip the car should know about: guidance first, then a preview, then the trip Directions shows.
    static func phoneTrip(guiding: [TimelineSegment]?, previewing: [TimelineSegment]?, planned: [TimelineSegment]?) -> PhoneTrip? {
        if let guiding, !guiding.isEmpty { return PhoneTrip(source: .guidance, segments: guiding) }
        if let plan = previewing ?? planned, !plan.isEmpty { return PhoneTrip(source: .plan, segments: plan) }
        return nil
    }

    /// The offer for a phone trip that isn't a drive, unless it was dismissed; `unnamed` titles a destination with no name.
    static func offer(_ trip: PhoneTrip?, dismissed: Set<String>, unnamed: String) -> Offer? {
        guard let trip, !isCarTrip(trip.segments), !parkingHandoff(trip.segments),
              let point = trip.segments.last(where: { !$0.geometry.isEmpty })?.geometry.last else { return nil }
        let key = "\(trip.source.rawValue):\(String(format: "%.4f,%.4f", point.lat, point.lng))"
        guard !dismissed.contains(key) else { return nil }
        let label = trip.segments.last.flatMap { ($0.end ?? $0.raw["end"])?["label"]?.stringValue }?
            .trimmingCharacters(in: .whitespaces).nilIfEmpty
        return Offer(key: key, place: CarPlace(id: key, title: label ?? unnamed, coordinates: point))
    }

    /// The phone's routing preferences for a drive the car guides: straight to the door, never parking and walking.
    static func routing(_ preferences: JSONValue) -> JSONValue {
        guard case .object(var values) = preferences else { return preferences }
        values["useKnownParkingLocations"] = .bool(false)
        values["useKnownVehicleLocations"] = .bool(false)
        return .object(values)
    }
}
