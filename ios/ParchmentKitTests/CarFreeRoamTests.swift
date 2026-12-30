import Foundation
import Testing
@testable import ParchmentKit

struct CarFreeRoamTests {
    let origin = Coordinates(lat: 35.220998, lng: -80.8185736)

    private func at(_ x: Double, _ y: Double) -> Coordinates { LocalMetres.offset(origin, east: x, north: y) }

    private func east(_ point: Coordinates) -> Double { LocalMetres.between(origin, point).east }

    private func lane(_ group: String, _ n: Int, _ x: Double, turn: Bool = false, reverse: Bool = false) -> CarRoadScene.Lane {
        let points = [at(x, -200), at(x, 200)]
        return CarRoadScene.Lane(group: group, number: n, width: 3.3, turnOnly: turn,
                                 points: reverse ? Array(points.reversed()) : points)
    }

    private var hawthorne: [CarRoadScene.Lane] {
        [lane("n", 0, 1.65, turn: true), lane("n", 1, 4.95), lane("n", 2, 8.25, turn: true),
         lane("s", 0, -1.65, reverse: true)]
    }

    private func displayed(_ center: CarLaneCenter, _ t: Double, _ x: Double, _ lanes: [CarRoadScene.Lane],
                           accuracy: Double = 1, course: Double = 0, estimated: Bool = false, speed: Double = 10) -> Double {
        let track = TrackedPosition(t: t, position: at(x, 0), speed: speed, heading: course,
                                    sigma: accuracy, accuracy: accuracy, estimated: estimated)
        let snap = RoadSnap(position: origin, bearing: course, offset: abs(x))
        return east(center.position(track, snap: snap, lanes: lanes))
    }

    @Test func threePreciseObservationsDistinguishATurnLane() {
        let center = CarLaneCenter()
        for t in [1.0, 1, 1, 2] { #expect(abs(displayed(center, t, 8.2, hawthorne) - 4.95) < 0.05) }
        #expect(abs(displayed(center, 3, 8.2, hawthorne) - 8.25) < 0.05)
        #expect(abs(displayed(center, 4, 1.6, hawthorne) - 8.25) < 0.05)
        #expect(abs(displayed(center, 5, 8.2, hawthorne, estimated: true) - 8.25) < 0.05)
        #expect(abs(displayed(center, 6, 8.2, hawthorne, accuracy: 7) - 4.95) < 0.05)
        #expect(abs(displayed(center, 7, -1.6, hawthorne, course: 180) + 1.65) < 0.05)
    }

    @Test func travelDirectionAndRoadIdentityTakePriorityOverProximity() {
        let center = CarLaneCenter()
        let left = [lane("n", 0, -1.8), lane("s", 0, 1.8, reverse: true)]
        #expect(abs(displayed(center, 1, 0, left) + 1.8) < 0.05)
        #expect(abs(displayed(center, 2, 0, left, course: 180) - 1.8) < 0.05)
        #expect(abs(displayed(center, 3, 0, hawthorne + [lane("exit", 0, -1.65)])) < 0.05)
        #expect(abs(displayed(center, 4, 0, [lane("parallel", 0, 14)])) < 0.05)
        #expect(abs(displayed(center, 5, 0, hawthorne, course: 90)) < 0.05)
        #expect(abs(displayed(center, 6, 0, hawthorne, speed: 0)) < 0.05)
    }

    @Test func aPocketAheadCannotPullTheCarIntoTheJunction() {
        let pocket = CarRoadScene.Lane(group: "n", number: 0, width: 3.3, turnOnly: false, points: [at(3, 4), at(3, 50)])
        #expect(abs(displayed(CarLaneCenter(), 1, 2, [pocket])) < 0.05)
    }

    @Test func loadsOnlyNearbyDrivableLinesAndIgnoresTruncatedLaneResults() throws {
        let streets = """
        {"features":[{"properties":{"class":"tertiary","oneway":1},
          "geometry":{"type":"MultiLineString","coordinates":[[[-80.8185736,35.20],[-80.8185736,35.24]],[[0,0],[0,1]]]}},
          {"properties":{"class":"service","service":"parking_aisle"},
          "geometry":{"type":"LineString","coordinates":[[-80.8185736,35.20],[-80.8185736,35.24]]}}]}
        """
        let motor = """
        {"more":false,"features":[{"properties":{"group":"-123","lane":0,"width":3.3,"turnOnly":false},
        "geometry":{"type":"LineString","coordinates":[[-80.81855,35.20],[-80.81855,35.24]]}}]}
        """
        let scene = CarRoadScene(around: origin, streets: streets, motorLanes: motor)
        #expect(scene.roads.count == 1)
        #expect(scene.roads.first?.oneway == 1)
        #expect(scene.lanes.first?.group == "-123")
        let partial = CarRoadScene(around: origin, streets: streets, motorLanes: motor.replacingOccurrences(of: "false", with: "true"))
        #expect(partial.lanes.isEmpty)
        let car = CarFreeRoam()
        let fix = Fix(t: 10, position: at(5, 0), accuracy: 5, speed: 10, heading: 0)
        #expect(car.receive(fix, scene: partial))
        let road = try #require(car.pose)
        #expect(abs(east(road.position)) < 0.1)
        car.refresh(scene)
        let shown = try #require(car.pose)
        #expect(abs(east(shown.position) - 2.15) < 0.1)
        #expect(!car.receive(fix, scene: scene))
        #expect(car.coast(at: 12, scene: scene))
        #expect(car.pose?.estimated == true)
        #expect(car.coast(at: 13, scene: scene))
        #expect(car.pose?.estimated == true)
        #expect(!car.coast(at: 22, scene: scene))
        car.reset()
        #expect(car.pose == nil)
        #expect(car.receive(fix, scene: nil))
        #expect(car.pose?.position == fix.position)
    }
}
