import CoreGraphics

/// A foldable's hinge as the shell reads it: how far it's open, and where it divides the window, if it crosses it.
nonisolated struct Hinge: Equatable, Sendable {
    enum Pose: Sendable { case closed, partiallyOpen, open }

    var pose: Pose?
    /// The system's division region, in the root's coordinates.
    var division: CGRect?

    init(pose: Pose? = nil, division: CGRect? = nil) {
        self.pose = pose
        self.division = division
    }

    /// Half open with the fold across the window: the map above it, the card below.
    var isTabletop: Bool {
        guard pose == .partiallyOpen, let division else { return false }
        return division.width > division.height
    }

    /// A fold running top to bottom, which the card must stay on the leading side of.
    var verticalDivision: CGRect? {
        division.flatMap { $0.height > $0.width ? $0 : nil }
    }
}

extension LayoutMode {
    init(regularWidth: Bool, compactHeight: Bool = false, hinge: Hinge) {
        self = hinge.isTabletop ? .tabletop : LayoutMode(regularWidth: regularWidth, compactHeight: compactHeight)
    }
}

extension FloatingSheetMetrics {
    /// The card's width for the window and fold: the whole width below a tabletop fold, never across a vertical one.
    static func width(window: CGSize, layout: LayoutMode, hinge: Hinge) -> CGFloat {
        if layout == .tabletop { return max(0, window.width - margin * 2) }
        let width = width(window: window, layout: layout)
        guard let division = hinge.verticalDivision, division.minX > 0 else { return width }
        return min(width, max(CompactWidth.minimum, division.minX - margin * 2))
    }

    /// How tall the tabletop card is: everything below the fold, less the margins.
    static func tabletopHeight(window: CGSize, hinge: Hinge) -> CGFloat? {
        guard hinge.isTabletop, let division = hinge.division else { return nil }
        return max(0, window.height - division.maxY - margin * 2)
    }

    /// How much of the map, from the screen's bottom edge, lies on the card's side of a tabletop fold.
    static func tabletopCover(window: CGSize, hinge: Hinge, safeBottom: CGFloat) -> CGFloat {
        guard hinge.isTabletop, let division = hinge.division else { return 0 }
        return max(0, window.height - division.minY) + safeBottom
    }
}
