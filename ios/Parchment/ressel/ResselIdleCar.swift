import CoreLocation
import ParchmentKit
import Ressel

/// Per display: the map owns the tile cache, and only its idle camera may follow these updates.
@MainActor
final class ResselIdleCar {
    private let tracker = CarFreeRoam()
    private var nearby: CarRoadScene?
    private var readAt: (position: Coordinates, time: Date)?
    private var reading: Task<Void, Never>?
    private var coaster: Task<Void, Never>?
    private var zoom = 15.0
    private var north = false
    var following = false

    func stop() {
        reading?.cancel()
        reading = nil
        coaster?.cancel()
        coaster = nil
        readAt = nil
        nearby = nil
        tracker.reset()
    }

    func update(_ location: CLLocation, on map: ResselMap, zoom: Double, north: Bool, follow: Bool) {
        self.zoom = zoom
        self.north = north
        following = follow
        let fix = Fix(t: location.timestamp.timeIntervalSince1970,
                      position: Coordinates(lat: location.coordinate.latitude, lng: location.coordinate.longitude),
                      accuracy: location.horizontalAccuracy, speed: location.speed >= 0 ? location.speed : nil,
                      heading: location.course >= 0 ? location.course : nil)
        if tracker.receive(fix, scene: nearby) {
            coaster?.cancel()
            if let pose = tracker.pose, pose.speed >= 0.7, abs(location.timestamp.timeIntervalSinceNow) < 3 {
                coaster = Task { [weak self, weak map] in
                    try? await Task.sleep(for: .seconds(2))
                    while !Task.isCancelled {
                        guard let self, let map, self.tracker.coast(at: Date().timeIntervalSince1970, scene: self.nearby) else { return }
                        self.draw(on: map)
                        try? await Task.sleep(for: .seconds(1))
                    }
                }
            }
        }
        draw(on: map)
    }

    private func draw(on map: ResselMap) {
        guard let pose = tracker.pose else { return }
        let at = pose.position
        map.showPlace(arrow: false, colour: ResselDrawing.number("#0a7aff"), ink: ResselDrawing.number("#ffffff"),
                      estimated: pose.estimated)
        map.placePose(lon: at.lng, lat: at.lat, heading: pose.heading ?? 0, route: -1, along: 0)
        if following { map.jump(lon: at.lng, lat: at.lat, zoom: zoom, bearing: north ? 0 : pose.heading ?? 0, pitch: 0) }
        refresh(around: at, on: map)
    }

    private func refresh(around at: Coordinates, on map: ResselMap) {
        guard reading == nil else { return }
        let now = Date()
        if let readAt, Geodesy.distanceMeters(readAt.position, at) < 120,
           now.timeIntervalSince(readAt.time) < (nearby?.roads.isEmpty == false ? 5 : 1) { return }
        readAt = (at, now)
        reading = Task { [weak self, weak map] in
            guard let map else { return }
            let scene = await Task.detached(priority: .utility) {
                let bounds = CarRoadScene.bounds(around: at)
                let streets = map.features(from: "basemap", part: "transportation", area: bounds,
                                           filter: #"["==",["geometry-type"],"LineString"]"#, limit: 1024)
                let lanes = map.features(from: "streets", part: "motor_lanes", area: bounds, filter: "", limit: 1024)
                return CarRoadScene(around: at, streets: streets, motorLanes: lanes)
            }.value
            guard !Task.isCancelled, let self else { return }
            self.reading = nil
            guard let pose = self.tracker.pose, Geodesy.distanceMeters(at, pose.position) < 120 else { return }
            self.nearby = scene
            self.tracker.refresh(scene)
            if pose.position != self.tracker.pose?.position || pose.heading != self.tracker.pose?.heading {
                self.draw(on: map)
            }
        }
    }
}
