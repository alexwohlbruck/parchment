import Testing
@testable import Parchment

struct PlanViewGlobeTests {
    @Test func rendersAsAGlobeBelowZoom12AndNeverOnAFlatProjection() {
        #expect(PlanView.globeRendersAt(globeProjection: true, zoom: 11.9))
        #expect(!PlanView.globeRendersAt(globeProjection: true, zoom: 12))
        #expect(!PlanView.globeRendersAt(globeProjection: false, zoom: 3))
    }

    @Test func showsASphereOnlyBelowZoom6() {
        #expect(PlanView.sphereVisibleAt(globeProjection: true, zoom: 5.9))
        #expect(!PlanView.sphereVisibleAt(globeProjection: true, zoom: 6))
        #expect(!PlanView.sphereVisibleAt(globeProjection: false, zoom: 2))
    }
}

struct PlanViewTopDownTests {
    @Test func toleratesTheHairOfPitchAnEasedAnimationSettlesOn() {
        #expect(PlanView.isTopDown(pitch: 0, globeRendering: false))
        #expect(PlanView.isTopDown(pitch: -0.0005, globeRendering: false))
        #expect(!PlanView.isTopDown(pitch: 0.01, globeRendering: false))
    }

    @Test func isNeverTopDownOnTheGlobe() {
        #expect(!PlanView.isTopDown(pitch: 0, globeRendering: true))
    }
}

struct PlanViewClipPlaneTests {
    @Test func putsFarFourTimesNearScaledByTheViewHeight() {
        let planes = PlanView.planClipPlanes(fov: PlanView.orthoFOV, viewHeight: 800)
        #expect(abs(planes.farZ / planes.nearZ - 4) < 0.005)
        #expect(abs(planes.nearZ - 45836.6) < 0.5)
        #expect(abs(PlanView.planClipPlanes(fov: PlanView.orthoFOV, viewHeight: 1600).nearZ - planes.nearZ * 2) < 0.005)
    }
}

struct PlanViewRoofEdgeTests {
    @Test func fadesFromSolidWhenFlatToNothingAt8DegreesEitherWay() {
        #expect(PlanView.roofEdgeOpacity(pitch: 0) == 1)
        #expect(PlanView.roofEdgeOpacity(pitch: 4) == 0.5)
        #expect(PlanView.roofEdgeOpacity(pitch: -2) == 0.75)
        #expect(PlanView.roofEdgeOpacity(pitch: 8) == 0)
        #expect(PlanView.roofEdgeOpacity(pitch: 45) == 0)
    }

    @Test func quantisesToTwoDecimals() {
        #expect(PlanView.roofEdgeOpacity(pitch: 1.234) == 0.85)
    }
}
