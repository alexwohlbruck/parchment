import Foundation
import ParchmentKit

/// A flight, as its row names it: by airport code, or the city where there is no airport.
nonisolated struct TimelineFlight: Equatable, Sendable {
    var from: String
    var to: String

    init?(_ segment: LocationHistorySegment) {
        guard let from = Self.label(segment.flight?.from), let to = Self.label(segment.flight?.to) else { return nil }
        self.from = from
        self.to = to
    }

    private static func label(_ end: LocationHistoryFlightEnd?) -> String? {
        end?.code?.nilIfEmpty ?? end?.name.nilIfEmpty
    }

    /// "LGA → CLT"
    var stations: String { t("timeline.ride.stations", ["from": from, "to": to]) }

    /// "Flew from LGA to CLT"
    var label: String { t("timeline.flight.label", ["from": from, "to": to]) }
}
