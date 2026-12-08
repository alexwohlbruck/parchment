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

struct RenderTierTests {
    private let gb: UInt64 = 1_000_000_000

    @Test func lowPowerModeSpendsLeast() {
        #expect(RenderTier.tier(lowPower: true, memory: 8 * gb, model: "iPhone18,1") == .battery)
    }

    @Test func olderOrSmallerDevicesBalance() {
        #expect(RenderTier.tier(lowPower: false, memory: 4 * gb, model: "iPhone14,5") == .balanced)
        #expect(RenderTier.tier(lowPower: false, memory: 6 * gb, model: "iPhone13,3") == .balanced)
        #expect(RenderTier.tier(lowPower: false, memory: 6 * gb, model: "iPhone14,2") == .high)
        #expect(RenderTier.tier(lowPower: false, memory: 8 * gb, model: "iPad16,3") == .high)
    }
}
