import Foundation

/// A stop's board from `/places/widgets/transit`, the stop page's own source, by the stop's point and name.
public enum StopBoardService {
    private nonisolated struct Envelope: Decodable {
        struct Data: Decodable { var value: TransitStopInfo }
        var data: Data
    }

    public static func board(_ stop: PlatformSnapshot.Stop, api: ApiClient) async throws -> TransitStopInfo {
        let envelope: Envelope = try await api.get("/places/widgets/transit", query: [
            "lat": String(stop.coordinates.lat), "lng": String(stop.coordinates.lng), "name": stop.name,
        ])
        return envelope.data.value
    }
}
