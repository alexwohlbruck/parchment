@testable import Parchment
import Testing

struct PointerGesturesTests {
    @Test func naturalPansWithTwoFingersAndZoomsWithTheWheel() {
        #expect(PointerGestures.natural.action(continuous: true) == .pan)
        #expect(PointerGestures.natural.action(continuous: false) == .zoom)
    }

    @Test func classicZoomsWithTwoFingersAndTheWheel() {
        #expect(PointerGestures.classic.action(continuous: true) == .zoom)
        #expect(PointerGestures.classic.action(continuous: false) == .zoom)
    }

    @Test func oneWheelNotchIsASmallStep() {
        let notch = ScrollZoom.levels(translation: ScrollZoom.pointsPerNotch, continuous: false)
        #expect(notch >= 0.1 && notch <= 0.15)
        #expect(ScrollZoom.levels(translation: -ScrollZoom.pointsPerNotch, continuous: false) == -notch)
    }

    @Test func aFastSpinNeverJumpsMoreThanTheCap() {
        #expect(ScrollZoom.levels(translation: 10_000, continuous: false) == ScrollZoom.maxStep)
        #expect(ScrollZoom.levels(translation: -10_000, continuous: true) == -ScrollZoom.maxStep)
    }

    @Test func aTrackpadZoomsOneLevelPerHundredPoints() {
        #expect(abs(ScrollZoom.levels(translation: 40, continuous: true) - 0.4) < 1e-9)
    }
}
