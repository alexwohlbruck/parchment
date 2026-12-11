import Foundation

/// `server/src/lib/place/booking/booking-kind.ts`: what booking a place means, read from its tags.
nonisolated enum BookingKind: String, Sendable, Equatable, CaseIterable {
    case table, stay, ahead

    typealias Tags = [String: String]

    enum Policy: String, Sendable, Equatable {
        case yes, recommended, required
    }

    private static let venueURLKeys = ["reservation:website", "website:reservation", "website:reservations", "website:booking"]
    private static let diningAmenities: Set = ["restaurant", "cafe", "bar", "pub", "biergarten", "food_court"]
    private static let lodgingTourism: Set = ["hotel", "motel", "hostel", "guest_house", "apartment", "chalet"]

    private static func reservationValue(_ tags: Tags) -> String? {
        (tags["reservation"] ?? tags["reservations"])?.trimmingCharacters(in: .whitespaces).lowercased()
    }

    static func policy(_ tags: Tags?) -> Policy? {
        tags.flatMap(reservationValue).flatMap(Policy.init(rawValue:))
    }

    static func isDining(_ tags: Tags) -> Bool {
        diningAmenities.contains(tags["amenity"] ?? "") || tags["cuisine"] != nil
    }

    static func isLodging(_ tags: Tags) -> Bool {
        lodgingTourism.contains(tags["tourism"] ?? "")
    }

    static func refusesReservations(_ tags: Tags) -> Bool {
        reservationValue(tags) == "no"
    }

    /// Nil when the place can't be booked. Lodging is bookable unless tagged otherwise.
    static func of(_ tags: Tags?) -> BookingKind? {
        guard let tags else { return nil }
        if isLodging(tags) { return refusesReservations(tags) ? nil : .stay }
        guard policy(tags) != nil else { return nil }
        return isDining(tags) ? .table : .ahead
    }

    /// From the tags, or for dining or lodging whose tags don't say, from a booking page known for it elsewhere.
    static func effective(_ tags: Tags, knownElsewhere: Bool) -> BookingKind? {
        let kind = of(tags)
        if kind != nil || !knownElsewhere || tags["reservation"] == "no" { return kind }
        if isLodging(tags) { return .stay }
        return isDining(tags) ? .table : nil
    }

    /// The place's own booking page from its tags, when it has a usable http(s) one.
    static func venueBookingURL(_ tags: Tags) -> String? {
        for key in venueURLKeys {
            guard let raw = tags[key]?.trimmingCharacters(in: .whitespaces), !raw.isEmpty else { continue }
            if WebLink.host(raw) != nil { return raw }
        }
        return nil
    }
}
