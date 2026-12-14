import Foundation
import Synchronization

/// The web's `lib/color/color-tint.ts`: tints an arbitrary colour into a background/foreground pair.
nonisolated struct HSL: Equatable, Sendable {
    var h: Double
    var s: Double
    var l: Double
}

/// `hsl()`, `hsla()`, and three- or six-digit hex, as the web parses them.
nonisolated func parseColorToHSL(_ input: String) -> HSL? {
    if input.range(of: "hsl", options: [.caseInsensitive, .anchored]) != nil, let match = try? hslPattern.prefixMatch(in: input),
       let h = Double(match.1), let s = Double(match.2), let l = Double(match.3) {
        return HSL(h: (h.truncatingRemainder(dividingBy: 360) + 360).truncatingRemainder(dividingBy: 360), s: s, l: l)
    }
    var hex = input.trimmingCharacters(in: .whitespacesAndNewlines)
    if hex.hasPrefix("#") { hex.removeFirst() }
    if hex.count == 3 { hex = String(hex.flatMap { [$0, $0] }) }
    guard hex.count == 6 else { return nil }
    let channels = stride(from: 0, to: 6, by: 2).map { offset in
        parseHexPrefix(hex.dropFirst(offset).prefix(2)).map { Double($0) / 255 }
    }
    guard let r = channels[0], let g = channels[1], let b = channels[2] else { return nil }
    let maxChannel = max(r, g, b)
    let minChannel = min(r, g, b)
    let l = (maxChannel + minChannel) / 2
    var h = 0.0
    var s = 0.0
    if maxChannel != minChannel {
        let d = maxChannel - minChannel
        s = l > 0.5 ? d / (2 - maxChannel - minChannel) : d / (maxChannel + minChannel)
        if maxChannel == r { h = (g - b) / d + (g < b ? 6 : 0) }
        else if maxChannel == g { h = (b - r) / d + 2 }
        else { h = (r - g) / d + 4 }
        h *= 60
    }
    return HSL(h: h, s: s * 100, l: l * 100)
}

/// Built once: a regex literal compiles on every call, and icons parse their colour on every render.
private nonisolated(unsafe) let hslPattern =
    #/^hsla?\(\s*(-?\d+(?:\.\d+)?)\s*,\s*(\d+(?:\.\d+)?)%?\s*,\s*(\d+(?:\.\d+)?)%?/#.ignoresCase()

/// JavaScript's `parseInt(text, 16)`: reads the leading hex digits and fails only when there are none.
private nonisolated func parseHexPrefix(_ text: Substring) -> Int? {
    let digits = text.prefix(while: \.isHexDigit)
    return digits.isEmpty ? nil : Int(digits, radix: 16)
}

nonisolated func hslToHex(_ hue: Double, _ saturation: Double, _ lightness: Double) -> String {
    let h = hue / 360
    let s = saturation / 100
    let l = lightness / 100
    func hueToRGB(_ p: Double, _ q: Double, _ t: Double) -> Double {
        var t = t
        if t < 0 { t += 1 }
        if t > 1 { t -= 1 }
        if t < 1 / 6 { return p + (q - p) * 6 * t }
        if t < 1 / 2 { return q }
        if t < 2 / 3 { return p + (q - p) * (2 / 3 - t) * 6 }
        return p
    }
    let r, g, b: Double
    if s == 0 {
        (r, g, b) = (l, l, l)
    } else {
        let q = l < 0.5 ? l * (1 + s) : l + s - l * s
        let p = 2 * l - q
        r = hueToRGB(p, q, h + 1 / 3)
        g = hueToRGB(p, q, h)
        b = hueToRGB(p, q, h - 1 / 3)
    }
    return "#" + [r, g, b].map { String(format: "%02x", Int(($0 * 255).rounded(.toNearestOrAwayFromZero))) }.joined()
}

nonisolated struct ColorTint: Equatable, Sendable {
    enum Variant: Sendable {
        case solid, ghost, dot
    }

    var background: String?
    var foreground: String
    var ring: String?
}

private nonisolated struct TintTarget {
    var l: Double
    var s: Double
}

private nonisolated struct TintTargets {
    var bg: TintTarget?
    var fg: TintTarget
    var ring: TintTarget?
}

private nonisolated func tintTargets(_ variant: ColorTint.Variant, isDark: Bool) -> TintTargets {
    switch (variant, isDark) {
    case (.solid, false): TintTargets(bg: .init(l: 88, s: 0.7), fg: .init(l: 30, s: 0.95), ring: .init(l: 30, s: 0.95))
    case (.solid, true): TintTargets(bg: .init(l: 30, s: 0.75), fg: .init(l: 88, s: 0.8), ring: .init(l: 21, s: 0.75))
    case (.ghost, false): TintTargets(bg: nil, fg: .init(l: 42, s: 1), ring: nil)
    case (.ghost, true): TintTargets(bg: nil, fg: .init(l: 80, s: 0.85), ring: nil)
    case (.dot, false): TintTargets(bg: .init(l: 88, s: 0.7), fg: .init(l: 30, s: 0.95), ring: nil)
    case (.dot, true): TintTargets(bg: .init(l: 21, s: 0.75), fg: .init(l: 42, s: 0.8), ring: nil)
    }
}

/// The web's `getCustomColorTint`. Nil when the colour can't be parsed; a ghost tint leaves the background to the caller.
nonisolated func customColorTint(_ color: String, variant: ColorTint.Variant, isDark: Bool) -> ColorTint? {
    let key = TintKey(color: color, variant: variant, isDark: isDark)
    if let known = tints.withLock({ $0[key] }) { return known }
    let tint = makeTint(color, variant: variant, isDark: isDark)
    tints.withLock { $0[key] = .some(tint) }
    return tint
}

private nonisolated struct TintKey: Hashable, Sendable {
    let color: String
    let variant: ColorTint.Variant
    let isDark: Bool
}

/// Every list row's icon asks on every render; there are only as many colours as the library uses.
private nonisolated let tints = Mutex<[TintKey: ColorTint?]>([:])

private nonisolated func makeTint(_ color: String, variant: ColorTint.Variant, isDark: Bool) -> ColorTint? {
    guard let hsl = parseColorToHSL(color) else { return nil }
    let targets = tintTargets(variant, isDark: isDark)
    func shade(_ target: TintTarget) -> String {
        hslToHex(hsl.h, min(100, hsl.s * target.s), target.l)
    }
    return ColorTint(
        background: targets.bg.map(shade),
        foreground: shade(targets.fg),
        ring: targets.ring.map(shade)
    )
}
