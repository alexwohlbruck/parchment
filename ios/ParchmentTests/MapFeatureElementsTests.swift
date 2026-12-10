import CoreGraphics
import Testing
@testable import Parchment

struct MapFeatureElementsTests {
    private typealias Candidate = MapFeatureElements.Candidate
    private let viewport = CGRect(x: 0, y: 0, width: 400, height: 800)

    private func candidate(_ kind: MapFeatureElements.Kind, _ key: String, _ index: Int, _ x: CGFloat, _ y: CGFloat) -> Candidate {
        Candidate(kind: kind, key: key, index: index, point: CGPoint(x: x, y: y))
    }

    @Test func readsSelectedThenStopsThenEachKindInListOrder() {
        let ordered = MapFeatureElements.ordered([
            candidate(.recent, "r", 0, 200, 400),
            candidate(.result, "b", 1, 210, 410),
            candidate(.stop, "to", 1, 10, 10),
            candidate(.result, "a", 0, 390, 790),
            candidate(.selected, "s", 0, 50, 50),
            candidate(.stop, "from", 0, 20, 20),
            candidate(.saved, "v", 0, 100, 100),
        ], viewport: viewport)
        #expect(ordered.map(\.key) == ["s", "from", "to", "a", "b", "v", "r"])
    }

    @Test func leavesOutWhatIsOffScreen() {
        let ordered = MapFeatureElements.ordered([candidate(.result, "in", 0, 10, 10), candidate(.result, "out", 1, -5, 10)],
                                                 viewport: viewport)
        #expect(ordered.map(\.key) == ["in"])
    }

    @Test func readsAPlaceDrawnTwiceOnceAsItsFirstKind() {
        let ordered = MapFeatureElements.ordered([candidate(.saved, "p", 0, 10, 10), candidate(.result, "p", 3, 10, 10)],
                                                 viewport: viewport)
        #expect(ordered.map(\.kind) == [.result])
    }

    @Test func capsAtThirtyKeepingStopsAndTheNearestToTheCentre() {
        let far = (0..<40).map { candidate(.result, "far\($0)", $0, 5, 5) }
        let near = candidate(.recent, "near", 0, 200, 400)
        let stops = (0..<3).map { candidate(.stop, "stop\($0)", $0, 395, 795) }
        let ordered = MapFeatureElements.ordered(far + [near] + stops, viewport: viewport)
        #expect(ordered.count == 30)
        #expect(ordered.prefix(3).map(\.key) == ["stop0", "stop1", "stop2"])
        #expect(ordered.contains { $0.key == "near" })
        #expect(ordered.last?.key == "near")
    }

    @Test func pansAThirdOfTheViewport() {
        let size = CGSize(width: 300, height: 600)
        #expect(MapFeatureElements.Pan.north.offset(in: size) == CGVector(dx: 0, dy: -200))
        #expect(MapFeatureElements.Pan.west.offset(in: size) == CGVector(dx: -100, dy: 0))
    }

    @Test func labelJoinsTheRowTextSkippingBlanks() {
        #expect(MapFeatureElements.label(["Blue Bottle Coffee", nil, " ", "Café", "0.4 mi"]) == "Blue Bottle Coffee, Café, 0.4 mi")
    }
}
