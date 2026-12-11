import Foundation

/// The web's `lib/color/contrast.ts`: WCAG 2 luminance and contrast.
nonisolated enum Contrast {
    /// WCAG 2 relative luminance of a colour as 0xRRGGBB; an alpha byte above it is ignored.
    static func relativeLuminance(_ rgb: UInt32) -> Double {
        let channels = [16, 8, 0].map { shift -> Double in
            let c = Double((rgb >> UInt32(shift)) & 0xFF) / 255
            return c <= 0.03928 ? c / 12.92 : pow((c + 0.055) / 1.055, 2.4)
        }
        return 0.2126 * channels[0] + 0.7152 * channels[1] + 0.0722 * channels[2]
    }

    /// WCAG 2 contrast ratio between two colours, from 1 to 21.
    static func ratio(_ a: UInt32, _ b: UInt32) -> Double {
        let (la, lb) = (relativeLuminance(a), relativeLuminance(b))
        return (max(la, lb) + 0.05) / (min(la, lb) + 0.05)
    }

    /// Six-digit hex, with or without `#`, as the web takes it.
    static func ratio(_ a: String, _ b: String) -> Double? {
        guard let a = rgb(a), let b = rgb(b) else { return nil }
        return ratio(a, b)
    }

    /// The colour with its lightness moved away from `background`, a percent at a time, until it reaches `minimum`.
    static func raised(_ rgb: UInt32, against background: UInt32, minimum: Double) -> UInt32 {
        guard ratio(rgb, background) < minimum, let hsl = parseColorToHSL(String(format: "%06x", rgb & 0xFFFFFF)) else { return rgb }
        let step = relativeLuminance(background) > 0.18 ? -1.0 : 1.0
        var lightness = hsl.l
        var candidate = rgb
        while ratio(candidate, background) < minimum, (0...100).contains(lightness + step) {
            lightness += step
            candidate = Self.rgb(hslToHex(hsl.h, hsl.s, lightness)) ?? candidate
        }
        return candidate
    }

    static func rgb(_ hex: String) -> UInt32? {
        let digits = hex.hasPrefix("#") ? hex.dropFirst() : Substring(hex)
        guard digits.count == 6 else { return nil }
        return UInt32(digits, radix: 16)
    }
}
