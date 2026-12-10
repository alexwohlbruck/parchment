import Foundation
@testable import Parchment
@testable import ParchmentKit
import Testing
import UIKit

struct AccentColorTests {
    @Test func parsesEveryStoredAccent() {
        for accent in AccentColor.allCases {
            #expect(AccentColor(stored: accent.rawValue) == accent)
        }
    }

    @Test(arguments: [nil, "", "wallpaper", "Cobalt", "primary"])
    func unknownValueFallsBackToParchment(_ stored: String?) {
        #expect(AccentColor(stored: stored) == .parchment)
    }

    @Test func storesTheChoiceUnderTheWebsSyncKey() throws {
        let defaults = try #require(UserDefaults(suiteName: "AccentColorTests"))
        defaults.removePersistentDomain(forName: "AccentColorTests")
        ThemeStore(defaults: defaults).accentColor = .cobalt
        #expect(defaults.string(forKey: "app.theme.accentColor") == "cobalt")
        #expect(ThemeStore(defaults: defaults).accentColor == .cobalt)
    }

    @Test func parchmentKeepsThePreviousTint() {
        let tint = AccentColor.parchment.primaryUIColor
        let light = tint.resolvedColor(with: UITraitCollection(userInterfaceStyle: .light))
        let dark = tint.resolvedColor(with: UITraitCollection(userInterfaceStyle: .dark))
        #expect(light.isClose(to: UIColor(hue: 36, saturation: 45, lightness: 37)))
        #expect(dark.isClose(to: UIColor(hue: 36, saturation: 50, lightness: 55)))
    }
}

private extension UIColor {
    func isClose(to other: UIColor) -> Bool {
        zip(rgba, other.rgba).allSatisfy { abs($0 - $1) < 1.0 / 255 }
    }

    var rgba: [CGFloat] {
        var (r, g, b, a): (CGFloat, CGFloat, CGFloat, CGFloat) = (0, 0, 0, 0)
        getRed(&r, green: &g, blue: &b, alpha: &a)
        return [r, g, b, a]
    }
}
