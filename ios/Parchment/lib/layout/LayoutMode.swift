import CoreGraphics

/// Phone sheets or the wide layout's floating card, from the window's horizontal size class (24b).
nonisolated enum LayoutMode: Sendable {
    case phone, wide

    init(regularWidth: Bool) {
        self = regularWidth ? .wide : .phone
    }

    /// The zoom buttons show on wide layouts until the user picks, as the web's desktop default.
    func zoomControlShown(chosen: Bool?) -> Bool {
        chosen ?? (self == .wide)
    }
}

/// The wide layout's sheet, as Apple Maps on iPad: a floating card of fixed width at the bottom-leading corner with
/// the phone sheet's three heights, growing upward from the search row.
nonisolated enum FloatingSheetMetrics {
    static let margin: CGFloat = 12
    static let compactWidth: CGFloat = 320
    static let regularWidth: CGFloat = 375
    /// Windows at least this wide (a 13-inch iPad in landscape, wide Stage Manager windows) take the wider card.
    static let regularWindow: CGFloat = 1100

    static func width(window: CGFloat) -> CGFloat {
        window >= regularWindow ? regularWidth : compactWidth
    }

    enum Detent: Int, CaseIterable, Comparable, Sendable {
        case peek, half, full

        static func < (a: Detent, b: Detent) -> Bool { a.rawValue < b.rawValue }

        var raised: Detent { Detent(rawValue: rawValue + 1) ?? .full }
        var lowered: Detent { Detent(rawValue: rawValue - 1) ?? .peek }
    }

    struct Heights: Equatable, Sendable {
        var peek: CGFloat
        var half: CGFloat
        var full: CGFloat

        /// Half is measured from content when it can be, else half the room; it never leaves peek to full's range.
        init(peek: CGFloat, half: CGFloat?, available: CGFloat) {
            full = max(available, peek)
            self.peek = min(peek, full)
            self.half = min(max(half ?? available / 2, self.peek), full)
        }

        subscript(detent: Detent) -> CGFloat {
            switch detent {
            case .peek: peek
            case .half: half
            case .full: full
            }
        }

        /// Where a drag lands: the height nearest where it was heading.
        func settle(projected height: CGFloat) -> Detent {
            Detent.allCases.min { abs(self[$0] - height) < abs(self[$1] - height) } ?? .peek
        }
    }

    struct MapPadding: Equatable, Sendable {
        var leading: CGFloat
        var bottom: CGFloat
    }

    /// At peek the card is a strip in the corner, so the map keeps clear of it from below; taller, it's a column
    /// down the leading side, so the map keeps clear of its trailing edge instead.
    static func mapPadding(_ detent: Detent, height: CGFloat, width: CGFloat, safeLeading: CGFloat, safeBottom: CGFloat) -> MapPadding {
        detent == .peek
            ? MapPadding(leading: 0, bottom: safeBottom + margin + height)
            : MapPadding(leading: safeLeading + margin + width + margin, bottom: 0)
    }
}
