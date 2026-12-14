import CoreGraphics

/// The column iPhone Duo keeps down its trailing edge for the status region. Beside that region the system puts a
/// page's bar buttons in it, so the map's buttons go there too, centred, as Safari's do.
nonisolated struct ControlColumn: Equatable, Sendable {
    /// The column's width: the trailing safe area.
    var width: CGFloat
    /// Where the column's room starts, below the status region, from the top of the safe area.
    var top: CGFloat
    /// Where the column's room ends, above the status region, from the bottom of the safe area. The cover held on its
    /// side one way puts the region at the column's foot.
    var bottom: CGFloat = 0

    /// Narrower than this, the safe area can't hold a control.
    static let minimumWidth: CGFloat = 52

    /// The trailing column, when the safe area holds a control there and the system draws over one end of it.
    /// `occlusions` are in the coordinates of a view laid out inside the safe area, `size` that view's size.
    static func trailing(size: CGSize, trailingInset: CGFloat, occlusions: [CGRect]) -> ControlColumn? {
        guard trailingInset >= minimumWidth else { return nil }
        let inColumn = occlusions.filter { $0.minX >= size.width - 1 }
        guard !inColumn.isEmpty else { return nil }
        let atTop = inColumn.filter { $0.midY < size.height / 2 }
        let atFoot = inColumn.filter { $0.midY >= size.height / 2 }
        return ControlColumn(width: trailingInset,
                             top: atTop.map(\.maxY).max() ?? 0,
                             bottom: atFoot.map(\.minY).min().map { max(0, size.height - $0) } ?? 0)
    }
}
