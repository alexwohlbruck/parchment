import Testing
@testable import Parchment

struct FrameCapTests {
    @Test func capableCoolDevicesUnlockDisplayRateWithoutHeavy3dTerrain() {
        #expect(FrameCap.fps(moving: true, gesture: true, guiding: false, lowPower: false, heavy3d: false) == FrameCap.displayRate)
        #expect(FrameCap.fps(moving: true, gesture: false, guiding: false, lowPower: false, heavy3d: false) == FrameCap.displayRate)
        #expect(FrameCap.fps(moving: true, gesture: true, guiding: true, lowPower: false, heavy3d: false) == FrameCap.displayRate)
    }

    @Test func heavy3dWarmThermalsLowEndAndGuidanceCapAt60() {
        #expect(FrameCap.fps(moving: true, gesture: true, guiding: false, lowPower: false, heavy3d: true) == 60)
        #expect(FrameCap.fps(moving: true, gesture: true, guiding: false, lowPower: false, thermal: .warm, heavy3d: false) == 60)
        #expect(FrameCap.fps(moving: true, gesture: true, guiding: false, lowPower: false, lowEnd: true, heavy3d: false) == 60)
        #expect(FrameCap.fps(moving: true, gesture: false, guiding: true, lowPower: false, heavy3d: false) == 60)
        #expect(FrameCap.fps(moving: false, gesture: false, guiding: false, lowPower: false, heavy3d: false) == 60)
    }

    @Test func lowPowerModeAndHotThermalsCapAt30AndGesturesAt60() {
        #expect(FrameCap.fps(moving: true, gesture: false, guiding: true, lowPower: true) == 30)
        #expect(FrameCap.fps(moving: true, gesture: true, guiding: false, lowPower: true) == 60)
        #expect(FrameCap.fps(moving: true, gesture: false, guiding: false, lowPower: false, thermal: .hot) == 30)
        #expect(FrameCap.fps(moving: true, gesture: true, guiding: false, lowPower: false, thermal: .hot) == 60)
    }

    @Test func sustainedFairThermalStateEscalatesToHot() {
        #expect(ThermalTier(.fair, warmDuration: 15) == .warm)
        #expect(ThermalTier(.fair, warmDuration: ThermalTier.sustainedWarmDuration) == .hot)
        #expect(ThermalTier(.nominal, warmDuration: 60) == .nominal)
    }

    @Test func placementIntervalStepsUpWhenWarmOrHot() {
        #expect(FrameCap.placementInterval(quality: .high, thermal: .nominal) == 0.15)
        #expect(FrameCap.placementInterval(quality: .balanced, thermal: .warm) == 0.20)
        #expect(FrameCap.placementInterval(quality: .battery, thermal: .hot) == 0.25)
        #expect(FrameCap.placementInterval(quality: .battery, thermal: .nominal) == 0.25)
    }
}

struct RenderTierTests {
    private let gb: UInt64 = 1_000_000_000

    @Test func lowPowerAndHotThermalsSpendLeast() {
        #expect(RenderTier.tier(lowPower: true, memory: 8 * gb, model: "iPhone18,1") == .battery)
        #expect(RenderTier.tier(lowPower: false, memory: 8 * gb, model: "iPhone18,1", thermal: .hot) == .battery)
        #expect(RenderTier.tier(lowPower: false, memory: 8 * gb, model: "iPhone18,1", thermal: .warm) == .balanced)
    }

    @Test func olderOrSmallerDevicesBalance() {
        #expect(RenderTier.tier(lowPower: false, memory: 4 * gb, model: "iPhone14,5") == .balanced)
        #expect(RenderTier.tier(lowPower: false, memory: 6 * gb, model: "iPhone13,3") == .balanced)
        #expect(RenderTier.tier(lowPower: false, memory: 6 * gb, model: "iPhone14,2") == .high)
        #expect(RenderTier.tier(lowPower: false, memory: 8 * gb, model: "iPad16,3") == .high)
    }
}
