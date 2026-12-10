import Foundation

/// A colour as a style JSON writes it: `#rgb`, `#rrggbb`, `rgb()`, `rgba()`, `hsl()` or `hsla()`. Channels are 0…1.
public nonisolated struct CSSColor: Equatable, Sendable {
    public var red: Double
    public var green: Double
    public var blue: Double
    public var alpha: Double

    public init(red: Double, green: Double, blue: Double, alpha: Double = 1) {
        self.red = red
        self.green = green
        self.blue = blue
        self.alpha = alpha
    }

    public init?(_ string: String) {
        let text = string.trimmingCharacters(in: .whitespaces).lowercased()
        if text.hasPrefix("#") {
            self.init(hex: text.dropFirst())
            return
        }
        guard let open = text.firstIndex(of: "("), text.hasSuffix(")") else { return nil }
        let function = text[..<open]
        let arguments = text[text.index(after: open)..<text.index(before: text.endIndex)]
            .split(whereSeparator: { $0 == "," || $0 == " " || $0 == "/" })
            .map(String.init)
        guard arguments.count == 3 || arguments.count == 4 else { return nil }
        let alpha = arguments.count == 4 ? Self.number(arguments[3]) : 1
        guard let alpha else { return nil }
        switch function {
        case "rgb", "rgba":
            let values = arguments.prefix(3).map { $0.hasSuffix("%") ? Self.number($0) : Double($0).map { $0 / 255 } }
            guard let r = values[0], let g = values[1], let b = values[2] else { return nil }
            self.init(red: r, green: g, blue: b, alpha: alpha)
        case "hsl", "hsla":
            guard let hue = Double(arguments[0].replacingOccurrences(of: "deg", with: "")),
                  let saturation = Self.number(arguments[1]),
                  let lightness = Self.number(arguments[2])
            else { return nil }
            let (r, g, b) = hslToRGB(hue: hue, saturation: saturation, lightness: lightness)
            self.init(red: r, green: g, blue: b, alpha: alpha)
        default:
            return nil
        }
        clamp()
    }

    private init?(hex: Substring) {
        let digits = hex.count == 3 ? String(hex.flatMap { [$0, $0] }) : String(hex)
        guard digits.count == 6 || digits.count == 8, let value = UInt64(digits, radix: 16) else { return nil }
        let bytes = digits.count == 8 ? value : value << 8 | 0xFF
        self.init(
            red: Double((bytes >> 24) & 0xFF) / 255,
            green: Double((bytes >> 16) & 0xFF) / 255,
            blue: Double((bytes >> 8) & 0xFF) / 255,
            alpha: Double(bytes & 0xFF) / 255
        )
    }

    /// `50%` as 0.5; a bare number as written.
    private static func number(_ text: String) -> Double? {
        text.hasSuffix("%") ? Double(text.dropLast()).map { $0 / 100 } : Double(text)
    }

    private mutating func clamp() {
        red = min(max(red, 0), 1)
        green = min(max(green, 0), 1)
        blue = min(max(blue, 0), 1)
        alpha = min(max(alpha, 0), 1)
    }
}
