import Testing
@testable import Parchment

struct FrameCapTests {
    @Test func gesturesAndFlightsDrawAtTheDisplayRate() {
        #expect(FrameCap.fps(moving: true, gesture: true, guiding: false, lowPower: false) == FrameCap.displayRate)
        #expect(FrameCap.fps(moving: true, gesture: false, guiding: false, lowPower: false) == FrameCap.displayRate)
    }

    @Test func aGestureDuringGuidanceStillGetsTheDisplayRate() {
        #expect(FrameCap.fps(moving: true, gesture: true, guiding: true, lowPower: false) == FrameCap.displayRate)
    }

    @Test func guidanceFollowingAndStillCameraAnimationsCapAt60() {
        #expect(FrameCap.fps(moving: true, gesture: false, guiding: true, lowPower: false) == 60)
        #expect(FrameCap.fps(moving: false, gesture: false, guiding: false, lowPower: false) == 60)
    }

    @Test func lowPowerModeCapsAt30AndGesturesAt60() {
        #expect(FrameCap.fps(moving: true, gesture: false, guiding: true, lowPower: true) == 30)
        #expect(FrameCap.fps(moving: true, gesture: true, guiding: false, lowPower: true) == 60)
    }
}
