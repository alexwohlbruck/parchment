import CoreGraphics

/// Port of `calculateFitPadding` (`web/src/lib/map/camera/map-padding.ts`): the gutters around the visible
/// area, plus a margin that scales with the viewport.
nonisolated enum MapPadding {
    struct Insets: Equatable {
        var top: CGFloat
        var right: CGFloat
        var bottom: CGFloat
        var left: CGFloat
    }

    private static let marginXFraction: CGFloat = 0.05
    private static let marginYFraction: CGFloat = 0.08
    private static let minMargin: CGFloat = 16
    private static let maxMargin: CGFloat = 100

    static func fit(visible: CGRect, width: CGFloat, height: CGFloat) -> Insets {
        let clamp = { (value: CGFloat) in max(minMargin, min(maxMargin, value)) }
        let marginX = clamp(width * marginXFraction)
        let marginY = clamp(height * marginYFraction)
        return Insets(
            top: max(0, visible.minY) + marginY,
            right: max(0, width - visible.maxX) + marginX,
            bottom: max(0, height - visible.maxY) + marginY,
            left: max(0, visible.minX) + marginX
        )
    }
}
