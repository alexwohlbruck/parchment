import CoreGraphics
@testable import Parchment
import Testing

struct StreetViewFramesTests {
    @Test func anUprightPhoneSpansTheWidthUnderTheStatusBar() {
        let frames = StreetViewFrames(size: CGSize(width: 402, height: 874), safe: (62, 0, 34, 0), compactWidth: true)
        #expect(frames.inset == CGRect(x: 8, y: 70, width: 386, height: 217.125))
        #expect(frames.controls == CGRect(x: 0, y: 62, width: 402, height: 778))
    }

    @Test func aPhoneOnItsSideGetsACornerCardBesideTheIslandThatLeavesTheImageryMostOfTheHeight() {
        let frames = StreetViewFrames(size: CGSize(width: 874, height: 402), safe: (0, 62, 21, 62), compactWidth: false)
        #expect(frames.inset.minX == 70)
        #expect(frames.inset.minY == 8)
        #expect(frames.inset.maxY <= 201)
        #expect(abs(frames.inset.width / frames.inset.height - 16 / 9) < 0.01)
    }

    @Test func aTabletsInsetIsACardAtMost360Wide() {
        let frames = StreetViewFrames(size: CGSize(width: 820, height: 1180), safe: (24, 0, 20, 0), compactWidth: false)
        #expect(frames.inset == CGRect(x: 8, y: 32, width: 360, height: 202.5))
    }

    @Test func theInsetDropsBelowAnOcclusionOverIt() {
        let frames = StreetViewFrames(size: CGSize(width: 402, height: 874), safe: (20, 0, 34, 0), compactWidth: true,
                                      occlusions: [CGRect(x: 150, y: 0, width: 100, height: 54)])
        #expect(frames.inset.minY == 62)
    }

    @Test func aBookFoldKeepsTheInsetLeadingAndTheControlsPastIt() {
        let fold = CGRect(x: 418, y: 0, width: 8, height: 900)
        let frames = StreetViewFrames(size: CGSize(width: 844, height: 900), safe: (24, 0, 20, 0), compactWidth: false, division: fold)
        #expect(frames.inset.maxX <= fold.minX)
        #expect(frames.controls.minX == fold.maxX)
    }

    @Test func aTabletopFoldKeepsTheInsetAboveIt() {
        let fold = CGRect(x: 0, y: 200, width: 900, height: 8)
        let frames = StreetViewFrames(size: CGSize(width: 900, height: 700), safe: (24, 0, 20, 0), compactWidth: false, division: fold)
        #expect(frames.inset.maxY == 192)
    }

    @Test func aFlatFoldablesControlsSitPastItsCrease() {
        let crease = CGRect(x: 418, y: 0, width: 8, height: 900)
        let frames = StreetViewFrames(size: CGSize(width: 844, height: 900), safe: (24, 0, 20, 0), compactWidth: false, crease: crease)
        #expect(frames.controls.minX == crease.maxX)
        #expect(frames.inset == CGRect(x: 8, y: 32, width: 360, height: 202.5))
    }

    @Test func aFoldableThatHidesItsCreaseKeepsTheControlsInTheTrailingHalf() {
        let frames = StreetViewFrames(size: CGSize(width: 844, height: 900), safe: (24, 0, 20, 0), compactWidth: false, foldable: true)
        #expect(frames.controls.minX == 422)
    }

    @Test func aFoldedFoldableAndAnyOtherDeviceCentreTheControls() {
        let folded = StreetViewFrames(size: CGSize(width: 402, height: 874), safe: (62, 0, 34, 0), compactWidth: true, foldable: true)
        let tablet = StreetViewFrames(size: CGSize(width: 820, height: 1180), safe: (24, 0, 20, 0), compactWidth: false)
        #expect(folded.controls.minX == 0)
        #expect(tablet.controls.minX == 0)
    }

    /// Flat open, iPhone Duo reports no division, so the steps would sit on the crease at the middle of the 951 pt screen.
    @Test func aFlatOpenDuoKeepsTheControlsPastTheCrease() {
        let screen = CGSize(width: 951, height: 669)
        let crease = Hinge(pose: .open).division(orCreaseIn: screen)
        #expect(crease == CGRect(x: 455.5, y: 0, width: 40, height: 669))
        let frames = StreetViewFrames(size: screen, safe: (0, 0, 20, 84), compactWidth: false, division: crease)
        #expect(frames.controls.minX == 495.5)
    }

    @Test func onlyAFlatOpenHingeGetsACreaseInPlaceOfADivision() {
        let screen = CGSize(width: 951, height: 669)
        #expect(Hinge().division(orCreaseIn: screen) == nil)
        #expect(Hinge(pose: .closed).division(orCreaseIn: screen) == nil)
        #expect(Hinge(pose: .open).division(orCreaseIn: CGSize(width: 669, height: 951)) == CGRect(x: 0, y: 455.5, width: 669, height: 40))
        let reported = CGRect(x: 455.5, y: 0, width: 40, height: 669)
        #expect(Hinge(pose: .partiallyOpen, division: reported).division(orCreaseIn: screen) == reported)
    }
}
