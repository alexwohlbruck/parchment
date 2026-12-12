import Foundation
import Observation
import ParchmentKit

/// Your vehicles on a transit trip (`trip-focus.store.ts`): each leg's lines polled by feed while the trip page or
/// guidance shows, and only the run each leg rides drawn, in its leg's colour.
@Observable
final class TripVehiclesStore {
    static let shared = TripVehiclesStore()

    private(set) var drawing: TransitVehicleDrawing?

    /// Polls every 5 s (×3 in Low Power Mode) for `segments` until cancelled, then clears the drawing.
    func follow(_ segments: [TimelineSegment]) async {
        let legs = TransitFocus.legs(segments)
        let feeds = TransitFocus.routeIdsByFeed(legs)
        defer { drawing = nil }
        guard !feeds.isEmpty else { return }
        var answers: [String: [TransitVehiclePosition]] = [:]
        while !Task.isCancelled {
            for feed in feeds {
                if let fresh = try? await TransitVehiclesService.vehicles(feedId: feed.feedId, routeIds: feed.routeIds) { answers[feed.feedId] = fresh }
            }
            guard !Task.isCancelled else { return }
            drawing = Self.drawing(answers.values.flatMap { $0 }, legs: legs, segments: segments)
            let slowdown = ProcessInfo.processInfo.isLowPowerModeEnabled ? 3.0 : 1
            try? await Task.sleep(for: .seconds(TransitVehiclesService.pollSeconds * slowdown))
        }
    }

    static func drawing(_ vehicles: [TransitVehiclePosition], legs: [TransitFocus.Leg], segments: [TimelineSegment]) -> TransitVehicleDrawing? {
        let yours = TransitFocus.yourVehicleIds(legs, vehicles)
        let shown = vehicles.filter { yours.contains($0.vehicleId) }.map { vehicle -> TransitVehiclePosition in
            var filled = vehicle
            let leg = legs.first { $0.feedId == vehicle.feedId && vehicle.routeId.map($0.routeIds.contains) == true }
            filled.routeColor = leg?.color ?? vehicle.routeColor
            if filled.routeType == nil, let leg { filled.routeType = segments[leg.segmentIndex].routeType.flatMap(gtfsType) }
            return filled
        }
        return shown.isEmpty ? nil : TransitVehicleDrawing(vehicles: shown, selected: nil)
    }

    /// A segment's route type, a GTFS number or a planner name, as the GTFS basic type the badge's glyph reads.
    private static func gtfsType(_ type: String) -> Int? {
        Int(type) ?? ["tram": 0, "cable_tram": 0, "aerial_lift": 0, "funicular": 0, "subway": 1, "rail": 2, "monorail": 2,
                      "bus": 3, "trolleybus": 3, "ferry": 4][type]
    }
}
