import Testing
import UIKit
@testable import Parchment

struct ContrastTests {
    @Test func spansOneToTwentyOne() {
        #expect(Contrast.ratio(0x777777, 0x777777) == 1)
        #expect(abs(Contrast.ratio(0x000000, 0xFFFFFF) - 21) < 1e-5)
    }

    @Test func isSymmetric() {
        #expect(Contrast.ratio("#dc2626", "#ffffff") == Contrast.ratio("#ffffff", "#dc2626"))
    }

    @Test func matchesPublishedWCAGValues() throws {
        #expect(abs(try #require(Contrast.ratio("#767676", "#ffffff")) - 4.54) < 0.005)
        #expect(abs(try #require(Contrast.ratio("#0000ff", "#ffffff")) - 8.59) < 0.005)
    }

    @Test func weightsGreenAboveRedAboveBlue() {
        #expect(Contrast.relativeLuminance(0x00FF00) > Contrast.relativeLuminance(0xFF0000))
        #expect(Contrast.relativeLuminance(0xFF0000) > Contrast.relativeLuminance(0x0000FF))
    }

    @Test func raisesTowardTheFarEnd() {
        let teal: UInt32 = 0x2DD4BF
        let onWhite = Contrast.raised(teal, against: 0xFFFFFF, minimum: 4.5)
        #expect(Contrast.ratio(onWhite, 0xFFFFFF) >= 4.5)
        #expect(Contrast.relativeLuminance(onWhite) < Contrast.relativeLuminance(teal))
        #expect(Contrast.raised(0x000000, against: 0xFFFFFF, minimum: 4.5) == 0x000000)
    }

    /// `themes.test.ts`: every accent's filled-button text at WCAG AA.
    @Test(arguments: AccentColor.allCases)
    func filledButtonTextReachesAA(_ accent: AccentColor) {
        for tokens in [accent.light, accent.dark] {
            #expect(Contrast.ratio(tokens.primary & 0xFFFFFF, tokens.primaryForeground & 0xFFFFFF) >= 4.5)
        }
    }

    @Test(arguments: AccentColor.allCases)
    func increasedContrastTintReachesAAOnTheBackground(_ accent: AccentColor) {
        #expect(Contrast.ratio(accent.highContrastPrimary(dark: false), 0xFFFFFF) >= 4.5)
        #expect(Contrast.ratio(accent.highContrastPrimary(dark: true), 0x000000) >= 4.5)
    }

    /// Sheets draw on system backgrounds with the system's secondary label, which reaches AA under Increase Contrast
    /// (at the default it's 3.4:1 on white, as in Apple's own apps).
    @Test(arguments: [UIUserInterfaceStyle.light, .dark])
    func secondaryTextOnSheetSurfacesReachesAAWithIncreasedContrast(_ style: UIUserInterfaceStyle) {
        let traits = UITraitCollection { $0.userInterfaceStyle = style; $0.accessibilityContrast = .high }
        for surface in [UIColor.systemBackground, .secondarySystemBackground, .systemGroupedBackground, .secondarySystemGroupedBackground] {
            let background = surface.resolvedColor(with: traits).rgb
            let text = UIColor.secondaryLabel.resolvedColor(with: traits).composited(over: background)
            #expect(Contrast.ratio(text, background) >= 4.5, "\(surface) \(style.rawValue)")
        }
    }

    /// Map controls draw label-coloured glyphs on glass, which is at its palest the system background with a fill.
    @Test(arguments: [UIUserInterfaceStyle.light, .dark])
    func mapControlGlyphsReachNonTextContrast(_ style: UIUserInterfaceStyle) {
        let traits = UITraitCollection(userInterfaceStyle: style)
        let surface = UIColor.tertiarySystemFill.resolvedColor(with: traits)
            .composited(over: UIColor.systemBackground.resolvedColor(with: traits).rgb)
        #expect(Contrast.ratio(UIColor.label.resolvedColor(with: traits).composited(over: surface), surface) >= 3)
    }
}

private extension UIColor {
    var rgb: UInt32 { composited(over: 0) }

    /// The opaque colour this one shows over a background.
    func composited(over background: UInt32) -> UInt32 {
        var (r, g, b, a): (CGFloat, CGFloat, CGFloat, CGFloat) = (0, 0, 0, 0)
        getRed(&r, green: &g, blue: &b, alpha: &a)
        let under = [16, 8, 0].map { CGFloat((background >> UInt32($0)) & 0xFF) / 255 }
        let mixed = zip([r, g, b], under).map { $0 * a + $1 * (1 - a) }
        return mixed.reduce(0) { ($0 << 8) | UInt32(($1 * 255).rounded()) }
    }
}
