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

    /// Half open like a book: the card takes the leading half, the map the trailing one.
    var isBook: Bool { pose == .partiallyOpen && verticalDivision != nil }

    /// The room a single centred page, such as sign-in, keeps to while half open: leading of a vertical fold, above a
    /// horizontal one, where the keyboard rises below it.
    func pageRoom(in size: CGSize) -> CGSize {
        guard pose == .partiallyOpen, let division else { return size }
        if let vertical = verticalDivision, vertical.minX > 0 { return CGSize(width: vertical.minX, height: size.height) }
        if division.minY > 0 { return CGSize(width: size.width, height: division.minY) }
        return size
    }

    /// The band iPhone Duo reports for its fold.
    static let creaseWidth: CGFloat = 40

    /// The division, or while flat open, when the system reports none, the crease across the middle of the long side.
    func division(orCreaseIn size: CGSize) -> CGRect? {
        if let division { return division }
        guard pose == .open, size.width > 0, size.height > 0 else { return nil }
        let half = Self.creaseWidth / 2
        return size.width > size.height
            ? CGRect(x: size.width / 2 - half, y: 0, width: Self.creaseWidth, height: size.height)
            : CGRect(x: 0, y: size.height / 2 - half, width: size.width, height: Self.creaseWidth)
    }
}

extension LayoutMode {
    init(regularWidth: Bool, compactHeight: Bool = false, hinge: Hinge) {
        self = hinge.isTabletop ? .tabletop : LayoutMode(regularWidth: regularWidth, compactHeight: compactHeight)
    }
}

extension FloatingSheetMetrics {
    /// The card's width for the window and fold: the whole width below a tabletop fold, the whole leading half in book
    /// posture, and never across a vertical fold.
    static func width(window: CGSize, layout: LayoutMode, hinge: Hinge) -> CGFloat {
        if layout == .tabletop { return max(0, window.width - margin * 2) }
        let width = width(window: window, layout: layout)
        guard layout.usesCard, let division = hinge.verticalDivision, division.minX > 0 else { return width }
        let leadingHalf = max(CompactWidth.minimum, division.minX - margin * 2)
        return hinge.isBook ? leadingHalf : min(width, leadingHalf)
    }

    /// An edge past the card, moved beyond the fold in book posture so nothing beside the card lands on the hinge.
    static func clearOfFold(_ x: CGFloat, hinge: Hinge) -> CGFloat {
        guard hinge.isBook, let division = hinge.verticalDivision, x > 0 else { return x }
        return max(x, division.maxX)
    }

    /// How tall the tabletop card is: everything below the fold to the screen's bottom edge, less the margins.
    static func tabletopHeight(window: CGSize, hinge: Hinge, safeBottom: CGFloat = 0) -> CGFloat? {
        guard hinge.isTabletop, let division = hinge.division else { return nil }
        return max(0, window.height + safeBottom - division.maxY - margin * 2)
    }

    /// How much of the map, from the screen's bottom edge, lies on the card's side of a tabletop fold.
    static func tabletopCover(window: CGSize, hinge: Hinge, safeBottom: CGFloat) -> CGFloat {
        guard hinge.isTabletop, let division = hinge.division else { return 0 }
        return max(0, window.height - division.minY) + safeBottom
    }
}
