import Foundation

/// "via {street}" for a route choice: the road it spends longest on.
public nonisolated enum RouteVia {
    /// The longest named road, by distance, among the steps of `mode`'s segments (canonical mode names).
    public static func street(_ trip: TripOption, mode: String = "driving") -> String? {
        var meters: [String: Double] = [:]
        var order: [String] = []
        for segment in trip.segments where TravelMode.canonical(segment.mode) == mode {
            for step in segment.raw["instructions"]?.arrayValue ?? [] {
                guard let object = step.objectValue, let instruction = NavInstruction(json: object),
                      let name = (instruction.streetName ?? instruction.streetRef)?.trimmingCharacters(in: .whitespaces).nilIfEmpty
                else { continue }
                if meters[name] == nil { order.append(name) }
                meters[name, default: 0] += instruction.distance
            }
        }
        return order.max { meters[$0, default: 0] < meters[$1, default: 0] }
    }
}
