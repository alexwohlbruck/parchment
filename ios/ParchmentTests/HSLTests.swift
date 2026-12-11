@testable import Parchment
@testable import ParchmentKit
import Testing

struct HSLTests {
    @Test func convertsWebThemePrimary() {
        let (r, g, b) = hslToRGB(hue: 36, saturation: 0.45, lightness: 0.37)
        #expect(abs(r - 0.5365) < 0.001)
        #expect(abs(g - 0.4033) < 0.001)
        #expect(abs(b - 0.2035) < 0.001)
    }

    @Test func handlesGreysAndWrappedHues() {
        #expect(hslToRGB(hue: 0, saturation: 0, lightness: 0.5) == (0.5, 0.5, 0.5))
        let (r, g, b) = hslToRGB(hue: 360, saturation: 1, lightness: 0.5)
        #expect(r == 1 && g == 0 && b == 0)
    }
}
