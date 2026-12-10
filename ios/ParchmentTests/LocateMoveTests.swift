@testable import Parchment
@testable import ParchmentKit
import Testing

struct LocateMoveTests {
    private let at = Coordinates(lat: 40.75, lng: -73.99)

    @Test func instantJumpsToZoom16() {
        let move = LocateMove(speed: .instant, to: at)
        #expect(move.kind == .jump)
        #expect(move.zoom == 16)
        #expect(move.center == at)
    }

    @Test func fastAndNormalFlyForAFixedTime() {
        #expect(LocateMove(speed: .fast, to: at).kind == .fly(duration: 0.5))
        #expect(LocateMove(speed: .normal, to: at).kind == .fly(duration: 1.5))
    }

    @Test func slowLeavesThePaceToTheEngine() {
        #expect(LocateMove(speed: .slow, to: at).kind == .fly(duration: nil))
    }

    @Test(arguments: [LocateFlySpeed.fast, .normal, .slow])
    func reduceMotionJumpsAtAnySpeed(_ speed: LocateFlySpeed) {
        #expect(LocateMove(speed: speed, to: at, reducesMotion: true).kind == .jump)
    }
}
