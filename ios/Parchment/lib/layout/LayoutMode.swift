import CoreGraphics

/// The shell's layout, chosen from the window alone (24b, 24d): phone sheets; the floating card on a phone on its side;
/// the floating card with the desktop controls on regular width; a foldable half open, map above the fold and card below.
nonisolated enum LayoutMode: Sendable {
    case phone, landscape, wide, tabletop

    /// Under this height a window is a phone on its side, whatever its width class.
    static let compactHeight: CGFloat = 480

    init(regularWidth: Bool, compactHeight: Bool = false) {
        self = compactHeight ? .landscape : regularWidth ? .wide : .phone
    }

    /// A window shorter than it is wide and under 480 tall: a phone on its side.
    static func isCompactHeight(_ window: CGSize) -> Bool {
        window.height > 0 && window.height < compactHeight && window.width > window.height
    }

    /// The bottom-leading floating card instead of the phone sheets.
    var usesCard: Bool { self != .phone }

    /// How long a phone layout reached from a card one must hold before its sheet presents. Folding to the cover
    /// passes through phone for a moment, and a sheet presented then stays up after the layout moves on.
    static let phoneSheetSettle: Duration = .milliseconds(400)

    /// Whether arriving here from `old` waits `phoneSheetSettle` before presenting the phone sheet.
    func holdsPhoneSheet(after old: LayoutMode) -> Bool {
        self == .phone && old.usesCard
    }

    /// The zoom buttons show on wide layouts until the user picks, as the web's desktop default; a narrow window has
    /// no room for them.
    func zoomControlShown(chosen: Bool?, narrow: Bool = false) -> Bool {
        !narrow && (chosen ?? (self == .wide))
    }
}

/// The phone rules for small, zoomed and narrow windows (24d).
nonisolated enum CompactWidth {
    /// The narrowest window the layout supports.
    static let minimum: CGFloat = 280
    /// Below this the dashboard's tiles take one column and the map controls drop to one column of three.
    static let narrow: CGFloat = 340
    /// The search field never gets narrower than this beside the sync chip and the avatar.
    static let searchFieldMinimum: CGFloat = 160

    static func isNarrow(_ width: CGFloat) -> Bool { width > 0 && width < narrow }

    static func tileColumns(narrow: Bool, accessibilitySize: Bool) -> Int {
        accessibilitySize || narrow ? 1 : 2
    }

    /// A narrow window shows the compass only while the map is turned.
    static func compassVisibility(_ visibility: CompassVisibility, narrow: Bool) -> CompassVisibility {
        narrow && visibility == .always ? .whileRotating : visibility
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

    /// A phone on its side keeps the card to the leading side, leaving at least as much map beside it.
    static func width(window: CGSize, layout: LayoutMode) -> CGFloat {
        let width = width(window: window.width)
        guard layout == .landscape else { return width }
        return min(width, max(CompactWidth.minimum, window.width / 2 - margin))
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

        /// Under this a wide card's half would be a strip, as on a foldable open on its side.
        static let shortCard: CGFloat = 650

        /// Half is measured from content when it can be, else half the room; it never leaves peek to full's range. A
        /// short wide card's half rises to two thirds of the room.
        init(peek: CGFloat, half: CGFloat?, available: CGFloat, wide: Bool = false) {
            full = max(available, peek)
            self.peek = min(peek, full)
            let floor = wide && available < Self.shortCard ? available * 2 / 3 : self.peek
            self.half = min(max(half ?? available / 2, self.peek, floor), full)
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

        /// Where a drag the card took from its scrolling content lands. Lifting the content carries the card to full,
        /// as a sheet that resizes before it scrolls; pulling it down settles by speed, never higher than it started.
        func settleScroll(from detent: Detent, height: CGFloat, expanding: Bool, velocity: CGFloat) -> Detent {
            let projected = height - velocity * 0.2
            if expanding, projected > self[detent] { return .full }
            return min(settle(projected: projected), detent)
        }
    }

    struct MapPadding: Equatable, Sendable {
        var leading: CGFloat
        var bottom: CGFloat
    }

    /// A side card takes the map's leading edge at every height, so raising or lowering it never moves the map.
    static func mapPadding(width: CGFloat, safeLeading: CGFloat) -> MapPadding {
        MapPadding(leading: safeLeading + margin + width + margin, bottom: 0)
    }

    /// The card stands on the screen's bottom edge at the same margin as its side; the home indicator's overlap is
    /// room inside it, so its content scrolls under the indicator.
    static func bottomRoom(safeBottom: CGFloat) -> CGFloat { max(0, safeBottom - margin) }
}

/// A content view's measured peek: what it shows above the fold of the sheet or card.
nonisolated enum SheetPeek {
    /// A phone sheet reaches down over the bottom safe area and keeps its peek 24 points under half the screen; the
    /// card stands above the safe area and caps its own heights.
    static func height(content: CGFloat, bottomInset: CGFloat, screenHeight: CGFloat, usesCard: Bool) -> CGFloat {
        usesCard ? content.rounded() : min((content - bottomInset).rounded(), screenHeight / 2 - 24)
    }

    /// A fixed peek grows to show the page's whole bar (actions, large title, subtitle, search field), up to `limit`.
    /// `below` is room under the content: none for a phone detent, which stops above the home indicator.
    static func clearingBar(_ bar: CGFloat?, peek: CGFloat, below: CGFloat = 0, limit: CGFloat) -> CGFloat {
        guard let bar, bar > 0 else { return peek }
        return max(peek, min(bar + 8 + below, limit))
    }
}
