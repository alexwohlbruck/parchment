import CoreGraphics
import Foundation
import Testing
@testable import ParchmentKit

/// A drive north into a roundabout of radius `radius`, round it with the traffic and out radially at `exit` degrees
/// from north.
private func roundaboutDrive(exit: Double, side: DrivingSide = .right, radius: Double = 18) -> NavRoute {
    let F = GuidanceFixtures.self
    let approach = F.polyline([(0, 120)])
    let entry = approach.last!
    let center = Geodesy.offset(entry, meters: radius, headingDeg: 0)
    // Right-hand traffic goes round anticlockwise: compass bearings from the centre fall from 180.
    let swept = side == .right ? (180 - exit + 360).truncatingRemainder(dividingBy: 360) : (exit + 180 + 360).truncatingRemainder(dividingBy: 360)
    let steps = max(2, Int(swept / 10))
    let ring = (1...steps).map { i -> Coordinates in
        let bearing = 180 + (side == .right ? -1 : 1) * swept * Double(i) / Double(steps)
        return Geodesy.offset(center, meters: radius, headingDeg: bearing)
    }
    let out = F.polyline([(exit, 150)], from: ring.last!).dropFirst()
    let geometry = approach + ring + out
    return NavRoute([NavSegmentInput(mode: "driving", geometry: geometry, instructions: [
        F.instruction("depart", geometry[0]),
        { var i = F.instruction("roundabout", entry); i.exitNumber = 2; return i }(),
        F.instruction("destination", geometry.last!),
    ], drivingSide: side)])
}

struct RoundaboutShapeTests {
    private func angle(_ route: NavRoute) throws -> Double {
        let step = try #require(route.steps.first { Roundabouts.isRoundabout($0.instruction) })
        return try #require(Roundabouts.shape(route, step)).exitAngle
    }

    @Test(arguments: [90.0, 0, -90, 45, -135])
    func readsTheExitAngleOffTheRoute(exit: Double) throws {
        #expect(abs(Bearing.delta(try angle(roundaboutDrive(exit: exit)), exit)) < 12)
    }

    @Test func readsItOnLeftHandRoadsAndBigCircles() throws {
        #expect(abs(Bearing.delta(try angle(roundaboutDrive(exit: 90, side: .left)), 90)) < 12)
        #expect(abs(Bearing.delta(try angle(roundaboutDrive(exit: -90, radius: 45)), -90)) < 15)
    }

    @Test func carriesTheRoutesDrivingSide() throws {
        let route = roundaboutDrive(exit: 90, side: .left)
        let step = try #require(route.steps.first { Roundabouts.isRoundabout($0.instruction) })
        #expect(Roundabouts.shape(route, step)?.drivingSide == .left)
    }

    @Test func otherStepsHaveNoShape() {
        let route = roundaboutDrive(exit: 0)
        #expect(Roundabouts.shape(route, route.steps[0]) == nil)
    }
}

struct RoundaboutGlyphTests {
    private func box(_ shape: RoundaboutShape) -> CGRect {
        SVGPath.cgPath(ManeuverIcon.glyph(.roundabout, roundabout: shape).d).boundingBoxOfPath
    }

    @Test(arguments: [-180.0, -135, -90, -30, 0, 30, 90, 135, 180])
    func everyExitDrawsInsideTheBox(exit: Double) {
        for side in [DrivingSide.right, .left] {
            let box = box(RoundaboutShape(exitAngle: exit, drivingSide: side))
            #expect(box.minX >= 0 && box.maxX <= 24 && box.minY >= 0 && box.maxY <= 24, "\(exit) \(side) \(box)")
        }
    }

    @Test func theExitArmPointsTheWayOut() {
        #expect(box(RoundaboutShape(exitAngle: 90, drivingSide: .right)).maxX > 20)
        #expect(box(RoundaboutShape(exitAngle: -90, drivingSide: .right)).minX < 4)
        #expect(box(RoundaboutShape(exitAngle: 0, drivingSide: .right)).minY < 3)
    }

    @Test func theCircleIsDrivenWithTheTraffic() {
        let right = ManeuverIcon.glyph(.roundabout, roundabout: RoundaboutShape(exitAngle: 90, drivingSide: .right))
        let left = ManeuverIcon.glyph(.roundabout, roundabout: RoundaboutShape(exitAngle: 90, drivingSide: .left))
        // A right exit is a quarter turn anticlockwise on the right, three quarters clockwise on the left.
        #expect(right.d.contains(" 0 0 "))
        #expect(left.d.contains(" 0 1 1 "))
        #expect(right.faint != nil && right.label.y == 11)
    }

    @Test func withoutAShapeTheStaticArrowStays() {
        #expect(ManeuverIcon.glyph(.roundabout) == ManeuverIcon.glyph(.roundabout, roundabout: nil, drivingSide: .left))
    }

    @Test func aUTurnSwingsWithTheTraffic() {
        #expect(!ManeuverIcon.glyph(.uturn, drivingSide: .right).mirrored)
        #expect(ManeuverIcon.glyph(.uturn, drivingSide: .left).mirrored)
    }
}
