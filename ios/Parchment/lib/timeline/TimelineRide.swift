import Foundation
import ParchmentKit

/// A trip the server matched to scheduled transit, as its row names it.
nonisolated struct TimelineRide: Equatable, Sendable {
    var legs: [LocationHistoryTransitLeg]

    init?(_ segment: LocationHistorySegment) {
        guard let legs = segment.transitLegs, !legs.isEmpty else { return nil }
        self.legs = legs
    }

    private var from: String { legs.first?.from.name ?? "" }
    private var to: String { legs.last?.to.name ?? "" }

    /// "Atlantic Av–Barclays Ctr → 25 St"
    var stations: String { t("timeline.ride.stations", ["from": from, "to": to]) }

    /// "Rode the R from Atlantic Av–Barclays Ctr to 25 St"
    var label: String {
        t("timeline.ride.label", ["lines": legs.map(\.line.name).joined(separator: ", "), "from": from, "to": to])
    }
}
