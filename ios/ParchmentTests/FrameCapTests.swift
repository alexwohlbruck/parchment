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

    @Test func phoneMapHolds30WithCarConnectedUnlessTouched() {
        #expect(FrameCap.fps(moving: true, gesture: false, guiding: true, lowPower: false, carConnected: true) == 30)
        #expect(FrameCap.fps(moving: false, gesture: false, guiding: false, lowPower: false, carConnected: true) == 30)
        #expect(FrameCap.fps(moving: true, gesture: true, guiding: false, lowPower: false, carConnected: true) == FrameCap.displayRate)
    }

    @Test func carMapNeverTakesTheDisplayRate() {
        #expect(FrameCap.carFps(gesture: true, guiding: false, lowPower: false) == 60)
        #expect(FrameCap.carFps(gesture: false, guiding: true, lowPower: false) == 60)
        #expect(FrameCap.carFps(gesture: false, guiding: false, lowPower: false) == 60)
    }

    @Test func carMapFollowingDropsTo30WhenWarmButPanningKeeps60() {
        #expect(FrameCap.carFps(gesture: false, guiding: true, lowPower: false, thermal: .warm) == 30)
        #expect(FrameCap.carFps(gesture: true, guiding: true, lowPower: false, thermal: .warm) == 60)
        #expect(FrameCap.carFps(gesture: true, guiding: false, lowPower: false, thermal: .warm) == 60)
        #expect(FrameCap.carFps(gesture: true, guiding: false, lowPower: false, thermal: .warm, heavy3d: true) == 30)
    }

    @Test func carMapHolds30WhenHotOrInLowPowerMode() {
        #expect(FrameCap.carFps(gesture: true, guiding: false, lowPower: false, thermal: .hot) == 30)
        #expect(FrameCap.carFps(gesture: false, guiding: true, lowPower: true) == 30)
    }

    @Test func onlySeriousOrCriticalThermalStateIsHot() {
        #expect(ThermalTier(.nominal) == .nominal)
        #expect(ThermalTier(.fair) == .warm)
        #expect(ThermalTier(.serious) == .hot)
        #expect(ThermalTier(.critical) == .hot)
    }

    @Test func aWarmDeviceKeepsBalancedQuality() {
        let memory: UInt64 = 8_000_000_000
        #expect(RenderTier.tier(lowPower: false, memory: memory, model: "iPhone17,1", thermal: ThermalTier(.fair)) == .balanced)
        #expect(RenderTier.tier(lowPower: false, memory: memory, model: "iPhone17,1", thermal: ThermalTier(.serious)) == .battery)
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

    @Test func carMapIsBalancedAtMost() {
        #expect(RenderTier.car(lowPower: false) == .balanced)
        #expect(RenderTier.car(lowPower: false, thermal: .warm) == .balanced)
        #expect(RenderTier.car(lowPower: false, thermal: .hot) == .battery)
        #expect(RenderTier.car(lowPower: true) == .battery)
    }

    @Test func phoneMapDropsOneTierWithCarConnected() {
        #expect(RenderTier.high.lowered == .balanced)
        #expect(RenderTier.balanced.lowered == .battery)
        #expect(RenderTier.battery.lowered == .battery)
    }

    @Test func antialiasingHalvesOnlyAtTheBatteryTier() {
        #expect(RenderTier.high.antialiasingSamples == 4)
        #expect(RenderTier.balanced.antialiasingSamples == 4)
        #expect(RenderTier.battery.antialiasingSamples == 2)
    }

    @Test func olderOrSmallerDevicesBalance() {
        #expect(RenderTier.tier(lowPower: false, memory: 4 * gb, model: "iPhone14,5") == .balanced)
        #expect(RenderTier.tier(lowPower: false, memory: 6 * gb, model: "iPhone13,3") == .balanced)
        #expect(RenderTier.tier(lowPower: false, memory: 6 * gb, model: "iPhone14,2") == .high)
        #expect(RenderTier.tier(lowPower: false, memory: 8 * gb, model: "iPad16,3") == .high)
    }
}
