import Foundation
import ParchmentKit

/// A saved trip (`server/src/schema/saved-trips.schema.ts`). Always end-to-end encrypted: `name` and `body` are
/// opened from its envelopes and held in memory only.
nonisolated struct SavedTrip: Identifiable, Equatable, Sendable {
    var row: [String: JSONValue]
    var name: String?
    var body: SavedTripBody?

    init?(json: JSONValue) {
        guard let row = json.objectValue, row["id"]?.stringValue != nil else { return nil }
        self.row = row
    }

    var id: String { row["id"]?.stringValue ?? "" }
    var metadataEncrypted: String? { row["metadataEncrypted"]?.stringValue }
    var bodyEncrypted: String? { row["bodyEncrypted"]?.stringValue }
    var archivedAt: String? { row["archivedAt"]?.stringValue }
    var createdAt: String { row["createdAt"]?.stringValue ?? "" }
    var isArchived: Bool { archivedAt != nil }
}

/// `{ request, trip }`: the trip URL's planning query, and the `TripOption`, of which this phase reads only its id
/// and times. Both are kept whole for Directions.
nonisolated struct SavedTripBody: Equatable, Sendable {
    var request: [String: JSONValue]
    var trip: [String: JSONValue]
    var tripId: String
    var startTime: String
    var endTime: String
}
