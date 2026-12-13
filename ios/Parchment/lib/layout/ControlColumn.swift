import CoreGraphics

/// The column iPhone Duo keeps down its trailing edge for the status region. Below that region the system puts a
/// page's bar buttons in it, so the map's buttons go there too, centred, as Safari's do.
nonisolated struct ControlColumn: Equatable, Sendable {
    /// The column's width: the trailing safe area.
    var width: CGFloat
    /// Where the column's room starts, below the status region, from the top of the safe area.
    var top: CGFloat

    /// Narrower than this, the safe area can't hold a control.
    static let minimumWidth: CGFloat = 52

    /// The trailing column, when the safe area holds a control there and the system draws over the top of it.
    /// `occlusions` are in the coordinates of a view laid out inside the safe area, `width` that view's width.
    static func trailing(width: CGFloat, trailingInset: CGFloat, occlusions: [CGRect]) -> ControlColumn? {
        guard trailingInset >= minimumWidth else { return nil }
        let inColumn = occlusions.filter { $0.minX >= width - 1 }
        guard let bottom = inColumn.map(\.maxY).max() else { return nil }
        return ControlColumn(width: trailingInset, top: bottom)
    }
}
