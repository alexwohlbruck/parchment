import Observation

/// What the app asks of the map engine, so the engine can be swapped behind `MapCanvas`.
protocol MapEngine: AnyObject {
    func resetNorth()
    func locate()
}

@Observable
final class MapStore {
    static let shared = MapStore()

    var bearing: Double = 0
    var isFollowingUser = false

    var isRotated: Bool { abs(bearing) > 0.5 }

    @ObservationIgnored weak var engine: MapEngine?

    func resetNorth() { engine?.resetNorth() }
    func locate() { engine?.locate() }
}
