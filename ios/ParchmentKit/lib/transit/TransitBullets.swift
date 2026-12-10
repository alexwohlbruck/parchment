import CoreGraphics

/// `transit-bullets.ts`: route bullets ordered and shaped as Portolan does it, so the panel and the map agree.
public nonisolated enum TransitBullets {
    /// Portolan's `bullet_order` style knob.
    public enum Order: Sendable { case color, feed, natural }

    /// The outlines Portolan's curation can put a bullet in.
    public enum Shape: String, CaseIterable, Sendable {
        case circle, square, rounded, notch, diamond, triangle, hexagon, octagon

        /// Anything missing or unknown reads as a circle.
        public init(curated: String?) { self = curated.flatMap(Shape.init(rawValue:)) ?? .circle }

        /// How much wider than tall the box must be for the outline to hold the same glyphs (`SHAPE_PAD`).
        public var pad: CGFloat {
            switch self {
            case .hexagon: 1.18
            case .octagon: 1.06
            case .diamond: 1.42
            case .triangle: 1.6
            default: 1
            }
        }

        /// The angular outlines' vertices on a unit box (`transit-bullets.ts:244-251`); nil for the rectangles.
        public var polygon: [CGPoint]? {
            let p = { (x: CGFloat, y: CGFloat) in CGPoint(x: x, y: y) }
            switch self {
            case .diamond: return [p(0.5, 0), p(1, 0.5), p(0.5, 1), p(0, 0.5)]
            case .triangle: return [p(0.5, 0), p(1, 1), p(0, 1)]
            case .hexagon: return [p(0.25, 0), p(0.75, 0), p(1, 0.5), p(0.75, 1), p(0.25, 1), p(0, 0.5)]
            case .octagon: return [p(0.29, 0), p(0.71, 0), p(1, 0.29), p(1, 0.71), p(0.71, 1), p(0.29, 1), p(0, 0.71), p(0, 0.29)]
            default: return nil
            }
        }
    }

    /// What ordering needs to know about a route.
    public struct Route: Sendable {
        public var label: String
        public var color: String?
        public var sortOrder: Int?
        public var id: String?

        public init(label: String, color: String? = nil, sortOrder: Int? = nil, id: String? = nil) {
            self.label = label
            self.color = color
            self.sortOrder = sortOrder
            self.id = id
        }
    }

    /// The corners a rectangular bullet takes.
    public enum Corners: Equatable, Sendable {
        case capsule
        case all(CGFloat)
        case topTrailing(CGFloat)
    }

    public struct Geometry: Equatable, Sendable {
        public var minWidth: CGFloat
        public var height: CGFloat
        /// Downward glyph shift, for the triangle.
        public var textShift: CGFloat
        public var corners: Corners
        public var isClipped: Bool

        public init(minWidth: CGFloat, height: CGFloat, textShift: CGFloat, corners: Corners, isClipped: Bool) {
            self.minWidth = minWidth
            self.height = height
            self.textShift = textShift
            self.corners = corners
            self.isClipped = isClipped
        }
    }

    private static let noColor = "888888"

    /// Hex without '#', upper-cased; Portolan's grey when it isn't 6 hex digits.
    public static func hex(_ color: String?) -> String {
        let hex = (color ?? "").replacingOccurrences(of: "#", with: "").trimmingCharacters(in: .whitespaces)
        return hex.wholeMatch(of: /[0-9a-fA-F]{6}/) != nil ? hex.uppercased() : noColor
    }

    /// Go's `strconv.Atoi`: "7X" is not a number.
    private static func asInt(_ s: String) -> Int? {
        let trimmed = s.trimmingCharacters(in: .whitespaces)
        return trimmed.wholeMatch(of: /[+-]?\d+/) != nil ? Int(trimmed) : nil
    }

    /// JavaScript's string order, by UTF-16 code unit.
    private static func codeUnitCmp(_ a: String, _ b: String) -> Int {
        a == b ? 0 : a.utf16.lexicographicallyPrecedes(b.utf16) ? -1 : 1
    }

    /// "2" before "10", numbers before letters, otherwise string order.
    public static func naturalCmp(_ a: String, _ b: String) -> Int {
        switch (asInt(a), asInt(b)) {
        case let (x?, y?): x < y ? -1 : x > y ? 1 : 0
        case (_?, nil): -1
        case (nil, _?): 1
        case (nil, nil): codeUnitCmp(a, b)
        }
    }

    /// Letter groups before number groups, as the MTA lists A,C,E … then 1,2,3.
    public static func lettersFirstCmp(_ a: String, _ b: String) -> Int {
        switch (asInt(a), asInt(b)) {
        case (_?, _?): naturalCmp(a, b)
        case (_?, nil): 1
        case (nil, _?): -1
        case (nil, nil): codeUnitCmp(a, b)
        }
    }

    /// A station's routes under one of Portolan's policies; `color` groups by bullet colour, letter groups first.
    public static func order<T>(_ items: [T], policy: Order = .color, read: (T) -> Route) -> [T] {
        let routes = items.map(read)
        let hexes = routes.map { hex($0.color) }
        let byId = { (a: Int, b: Int) in codeUnitCmp(routes[a].id ?? "", routes[b].id ?? "") }
        var indices = Array(items.indices)
        let compare: (Int, Int) -> Int
        switch policy {
        case .feed:
            let rank = { (i: Int) in routes[i].sortOrder.flatMap { $0 < 0 ? nil : $0 } ?? Int.max }
            compare = { a, b in
                rank(a) != rank(b) ? (rank(a) < rank(b) ? -1 : 1) : nonZero(naturalCmp(routes[a].label, routes[b].label), byId(a, b))
            }
        case .natural:
            compare = { a, b in nonZero(naturalCmp(routes[a].label, routes[b].label), byId(a, b)) }
        case .color:
            var representative: [String: String] = [:]
            for (i, route) in routes.enumerated() {
                if let current = representative[hexes[i]], naturalCmp(route.label, current) >= 0 { continue }
                representative[hexes[i]] = route.label
            }
            compare = { a, b in
                let ha = hexes[a], hb = hexes[b]
                if ha != hb { return nonZero(lettersFirstCmp(representative[ha]!, representative[hb]!), codeUnitCmp(ha, hb)) }
                return nonZero(naturalCmp(routes[a].label, routes[b].label), byId(a, b))
            }
        }
        indices.sort { a, b in nonZero(compare(a, b), a < b ? -1 : 1) < 0 }
        return indices.map { items[$0] }
    }

    private static func nonZero(_ first: Int, _ second: @autoclosure () -> Int) -> Int {
        first != 0 ? first : second()
    }

    /// Perceived luminance, 0-255, with the bullet baker's weights.
    public static func luma(_ color: String?) -> Double {
        let n = Int(hex(color), radix: 16) ?? 0
        return 0.299 * Double(n >> 16) + 0.587 * Double((n >> 8) & 255) + 0.114 * Double(n & 255)
    }

    /// A valid curated glyph colour wins; otherwise dark glyphs on a light bullet, past the baker's 160.
    public static func textColor(_ color: String?, curated: String? = nil) -> String {
        let own = (curated ?? "").replacingOccurrences(of: "#", with: "").trimmingCharacters(in: .whitespaces)
        if own.wholeMatch(of: /[0-9a-fA-F]{6}/) != nil { return "#\(own)" }
        return luma(color) > 160 ? "#111111" : "#ffffff"
    }

    /// One or two glyphs sit in a square box; a word becomes a pill.
    public static func isCompact(_ label: String) -> Bool { label.count <= 2 }

    /// The shape at a box height, with the baker's 14 pt ratios scaled to it (`bulletGeometry`).
    public static func geometry(_ shape: Shape, compact: Bool, height h: CGFloat) -> Geometry {
        let radius = { (r: CGFloat) in (r / 14 * h * 10).rounded() / 10 }
        let corners: Corners = switch shape {
        case .rounded: .all(radius(min(4, 14 / 3)))
        case .notch: .topTrailing(radius(6))
        case .circle: compact ? .capsule : .all(radius(3.5))
        default: .all(0)
        }
        return Geometry(
            minWidth: (h * shape.pad).rounded(),
            height: (shape == .triangle ? h * 1.15 : h).rounded(),
            textShift: shape == .triangle ? radius(2.5) : 0,
            corners: corners,
            isClipped: shape.polygon != nil
        )
    }
}
