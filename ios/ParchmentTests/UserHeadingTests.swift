@testable import Parchment
@testable import ParchmentKit
import Testing

struct UserHeadingTests {
    @Test func widensTheBeamAsTheCompassGrowsUnsure() {
        #expect(UserHeading.spread(accuracy: nil) == 1)
        #expect(UserHeading.spread(accuracy: -1) == 2.4)
        #expect(UserHeading.spread(accuracy: 5) == 0.55)
        #expect(abs(UserHeading.spread(accuracy: 35) - 1.475) < 1e-9)
        #expect(UserHeading.spread(accuracy: 90) == 2.4)
    }

    @Test func prefersTheCompassAndPairsAccuracyOnlyWithIt() {
        #expect(UserHeading.beam(compass: 90, compassAccuracy: 10, course: 180) == (heading: 90, spread: 0.55))
        #expect(UserHeading.beam(compass: nil, compassAccuracy: 10, course: 180) == (heading: 180, spread: 1))
        #expect(UserHeading.beam(compass: nil, compassAccuracy: nil, course: nil).heading == nil)
    }

    @Test func redrawsOnlyPastTheWebsSteps() {
        #expect(UserHeading.changed(from: nil, to: (90, 1)))
        #expect(!UserHeading.changed(from: (90, 1), to: (90.6, 1.01)))
        #expect(UserHeading.changed(from: (90, 1), to: (91, 1)))
        #expect(UserHeading.changed(from: (90, 1), to: (90, 1.03)))
        #expect(UserHeading.changed(from: (90, 1), to: (nil, 1)))
        #expect(!UserHeading.changed(from: (nil, 1), to: (nil, 1)))
    }

    @Test func desaturatesLikeCSS() {
        let grey = Saturate.apply(CSSColor(red: 0, green: 0.48, blue: 1), amount: 0)
        #expect(abs(grey.red - grey.green) < 1e-9 && abs(grey.green - grey.blue) < 1e-9)
        #expect(Saturate.apply(CSSColor(red: 1, green: 1, blue: 1), amount: 0.4) == CSSColor(red: 1, green: 1, blue: 1))
    }
}
