import Foundation
import Testing
@testable import Parchment

struct ColorTintTests {
    private nonisolated static let categoryColors = [
        ("food_and_drink", "#FF9933", "#FBCB6A"),
        ("education", "hsl(30, 50%, 38%)", "hsl(30, 50%, 70%)"),
        ("medical", "hsl(0, 90%, 60%)", "hsl(0, 70%, 70%)"),
        ("sport_and_leisure", "hsl(190, 75%, 38%)", "hsl(190, 60%, 70%)"),
        ("store", "hsl(210, 75%, 53%)", "hsl(210, 70%, 75%)"),
        ("arts_and_entertainment", "hsl(320, 85%, 60%)", "hsl(320, 70%, 75%)"),
        ("commercial_services", "hsl(250, 75%, 60%)", "hsl(260, 70%, 75%)"),
        ("park", "hsl(110, 70%, 28%)", "hsl(110, 55%, 65%)"),
        ("default", "hsl(210, 20%, 43%)", "hsl(210, 20%, 70%)"),
    ]

    private func hsl(_ hex: String?) -> HSL { parseColorToHSL(hex!)! }

    private func luminance(_ hex: String) -> Double {
        let channels = [1, 3, 5].map { offset in
            let start = hex.index(hex.startIndex, offsetBy: offset)
            let c = Double(Int(hex[start..<hex.index(start, offsetBy: 2)], radix: 16)!) / 255
            return c <= 0.03928 ? c / 12.92 : pow((c + 0.055) / 1.055, 2.4)
        }
        return 0.2126 * channels[0] + 0.7152 * channels[1] + 0.0722 * channels[2]
    }

    private func contrast(_ a: String, _ b: String) -> Double {
        let (hi, lo) = (max(luminance(a), luminance(b)), min(luminance(a), luminance(b)))
        return (hi + 0.05) / (lo + 0.05)
    }

    @Test func acceptsBothNotationsThePaletteEmits() {
        #expect(customColorTint("#FF9933", variant: .solid, isDark: false) != nil)
        #expect(customColorTint("hsl(210, 75%, 53%)", variant: .solid, isDark: false) != nil)
    }

    @Test func returnsNilForAnUnparseableColour() {
        #expect(customColorTint("rebeccapurple", variant: .solid, isDark: false) == nil)
        #expect(customColorTint("", variant: .solid, isDark: false) == nil)
    }

    @Test func keepsTheSourceHue() {
        let source = hsl("#1975d8")
        let tint = customColorTint("#1975d8", variant: .solid, isDark: false)!
        #expect(abs(hsl(tint.background).h - source.h) < 2)
        #expect(abs(hsl(tint.foreground).h - source.h) < 2)
    }

    @Test func lightBackgroundAndDarkGlyphInvertingInDarkMode() {
        let light = customColorTint("hsl(210, 75%, 53%)", variant: .solid, isDark: false)!
        let dark = customColorTint("hsl(210, 70%, 75%)", variant: .solid, isDark: true)!
        #expect(hsl(light.background).l > hsl(light.foreground).l)
        #expect(hsl(dark.background).l < hsl(dark.foreground).l)
    }

    @Test func normalisesSourceLightnessesOntoOneRamp() {
        let park = customColorTint("hsl(110, 70%, 28%)", variant: .solid, isDark: false)!
        let store = customColorTint("hsl(210, 75%, 53%)", variant: .solid, isDark: false)!
        #expect(abs(hsl(park.background).l - hsl(store.background).l) < 0.5)
    }

    @Test func leavesTheGhostBackgroundToTheCaller() throws {
        let tint = customColorTint("#FF9933", variant: .ghost, isDark: false)!
        #expect(tint.background == nil)
        #expect(try #/^#[0-9a-f]{6}$/#.wholeMatch(in: tint.foreground) != nil)
    }

    @Test(arguments: categoryColors)
    func clearsTheNonTextContrastFloor(_ category: (String, String, String)) {
        let light = customColorTint(category.1, variant: .solid, isDark: false)!
        let dark = customColorTint(category.2, variant: .solid, isDark: true)!
        #expect(contrast(light.background!, light.foreground) > 3)
        #expect(contrast(dark.background!, dark.foreground) > 3)
    }
}

struct IconNameTests {
    @Test func lucideAffixesNameTheSameGlyph() {
        let codepoint = LucideIcon.codepoint("TrainFront")
        #expect(codepoint != nil)
        #expect(LucideIcon.codepoint("TrainFrontIcon") == codepoint)
        #expect(LucideIcon.codepoint("LucideTrainFront") == codepoint)
    }

    @Test func filterResolvesToTheFontsFunnel() {
        #expect(LucideIcon.codepoint("Filter") != nil)
    }

    @Test func unknownNamesFallBack() {
        #expect(LucideIcon.codepoint("NoSuchIcon") == nil)
        #expect(LucideIcon.glyph("NoSuchIcon") == LucideIcon.glyph("Folder"))
        #expect(!LucideIcon.glyph("Folder").isEmpty)
        #expect(MakiIcon.assetName("no-such-icon") == "maki/marker")
        #expect(MakiIcon.assetName("bus") == "maki/bus")
    }
}

struct ThemeColorTests {
    @Test func everyStoredStringParses() {
        for color in ThemeColor.allCases {
            #expect(ThemeColor(stored: color.rawValue) == color)
        }
        #expect(ThemeColor.allCases.count == 19)
        #expect(ThemeColor.allCases.allSatisfy { $0 == .primary || $0.hue != nil })
    }

    @Test func unknownFallsBackToCobalt() {
        #expect(ThemeColor(stored: "zinc") == .cobalt)
        #expect(ThemeColor(stored: nil) == .cobalt)
    }

    @Test func aNameTheAppDoesntOfferDrawsAsCobaltNotAsALiteral() {
        #expect(ThemeColor.resolve("emerald") == (.cobalt, nil))
        #expect(ThemeColor.resolve("amber") == (.amber, nil))
        #expect(ThemeColor.resolve("#FF9933") == (.cobalt, "#FF9933"))
        #expect(ThemeColor.resolve("hsl(30, 50%, 38%)") == (.cobalt, "hsl(30, 50%, 38%)"))
    }
}
