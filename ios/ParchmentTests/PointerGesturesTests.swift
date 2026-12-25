@testable import Parchment
import CoreGraphics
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

    @Test func naturalDragsPanAndASecondaryClickOnlyOpensTheMenu() {
        #expect(PointerGestures.natural.motion(for: PointerDrag()) == .pan)
        #expect(PointerGestures.natural.motion(for: PointerDrag(control: true)) == .pan)
        #expect(PointerGestures.natural.motion(for: PointerDrag(secondary: true)) == nil)
        #expect(PointerGestures.natural.motion(for: PointerDrag(secondary: true, option: true)) == nil)
    }

    @Test func classicSecondaryAndControlDragsTurnAndTiltAsTheWeb() {
        #expect(PointerGestures.classic.motion(for: PointerDrag()) == .pan)
        #expect(PointerGestures.classic.motion(for: PointerDrag(secondary: true)) == .rotateAndTilt)
        #expect(PointerGestures.classic.motion(for: PointerDrag(control: true)) == .rotateAndTilt)
        #expect(PointerGestures.classic.motion(for: PointerDrag(secondary: true, shift: true)) == .rotateAndTilt)
    }

    @Test func optionAndShiftDragsWorkInBothSchemes() {
        for scheme in PointerGestures.allCases {
            #expect(scheme.motion(for: PointerDrag(option: true)) == .rotate)
            #expect(scheme.motion(for: PointerDrag(shift: true)) == .tilt)
        }
    }

    @Test func aSecondaryDragTurnsAcrossAndTiltsUpAtTheWebsRates() {
        let camera = PointerDrag.orientation(.rotateAndTilt, from: (10, 20), translation: CGPoint(x: 50, y: -20))
        #expect(camera.bearing == 50)
        #expect(camera.pitch == 30)
    }

    @Test func modifierDragsMoveOneAxis() {
        let rotated = PointerDrag.orientation(.rotate, from: (10, 20), translation: CGPoint(x: 40, y: 40))
        #expect(rotated.bearing == 30 && rotated.pitch == 20)
        let tilted = PointerDrag.orientation(.tilt, from: (10, 20), translation: CGPoint(x: 40, y: -40))
        #expect(tilted.bearing == 10 && tilted.pitch == 40)
        let panned = PointerDrag.orientation(.pan, from: (10, 20), translation: CGPoint(x: 40, y: 40))
        #expect(panned.bearing == 10 && panned.pitch == 20)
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
