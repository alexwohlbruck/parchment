import Foundation
import ParchmentKit

/// An inbound realtime frame, `{ id?, event, timestamp?, payload }`.
nonisolated struct RealtimeFrame: Equatable, Sendable {
    var id: String?
    var event: String
    var timestamp: String?
    var payload: JSONValue

    /// Nil for a frame to ignore: not JSON, not an object, or without an `event`.
    static func parse(_ text: String) -> RealtimeFrame? {
        guard let value = try? JSONValue(text: text), let event = value["event"]?.stringValue, !event.isEmpty else { return nil }
        return RealtimeFrame(id: value["id"]?.stringValue, event: event, timestamp: value["timestamp"]?.stringValue,
                             payload: value["payload"] ?? .null)
    }
}
