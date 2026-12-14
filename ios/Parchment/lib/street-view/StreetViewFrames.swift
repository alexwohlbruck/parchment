import CoreGraphics

/// Where street view puts the inset, and the span its toolbar and credit centre in, clear of any fold.
nonisolated struct StreetViewFrames: Equatable, Sendable {
    var inset: CGRect
    var controls: CGRect
    var size: CGSize

    static let margin: CGFloat = 8
    /// The inset as a corner card, when the window isn't a phone held upright.
    static let maxInsetWidth: CGFloat = 360
    /// The imagery keeps at least half the window's height.
    static let maxInsetShare: CGFloat = 0.5

    /// `StreetViewPip.vue`'s inset, kept 16:9: full width under the status bar on a phone held upright, otherwise a
    /// card in the top leading corner. It stays out of the safe area and the system's occlusions (iPhone Duo's status
    /// region), on the leading side of a vertical fold and above a horizontal one. The controls stay off a flat
    /// foldable's `crease`, or keep to the trailing half of an open `foldable` that doesn't say where its crease is.
    init(size: CGSize, safe: (top: CGFloat, leading: CGFloat, bottom: CGFloat, trailing: CGFloat),
         compactWidth: Bool, division: CGRect? = nil, occlusions: [CGRect] = [], crease: CGRect? = nil, foldable: Bool = false) {
        let m = Self.margin
        let vertical = division.flatMap { $0.height > $0.width && $0.minX > 0 ? $0 : nil }
        let horizontal = division.flatMap { $0.width >= $0.height && $0.minY > 0 ? $0 : nil }
        let left = safe.leading + m
        let right = min(size.width - safe.trailing, vertical?.minX ?? .greatestFiniteMagnitude) - m
        let span = left...max(left, right)
        let occluded = occlusions.filter { $0.minY < size.height / 2 && span.overlaps($0.minX...$0.maxX) }.map(\.maxY).max() ?? 0
        let top = max(safe.top, occluded) + m
        let upright = compactWidth && size.height > size.width && vertical == nil
        var width = max(0, right - left)
        if !upright { width = min(width, Self.maxInsetWidth) }
        var height = width * 9 / 16
        let bottomLimit = horizontal.map { $0.minY - m } ?? size.height * Self.maxInsetShare
        if top + height > bottomLimit {
            height = max(0, bottomLimit - top)
            width = height * 16 / 9
        }
        let flatCrease = crease.flatMap { $0.height > $0.width && $0.minX > 0 ? $0 : nil }
        let unknownCrease = foldable && !compactWidth ? size.width / 2 : 0
        let controlsLeft = max(safe.leading, vertical?.maxX ?? flatCrease?.maxX ?? unknownCrease)
        self.size = size
        inset = CGRect(x: left, y: top, width: width, height: height)
        controls = CGRect(x: controlsLeft, y: safe.top, width: max(0, size.width - safe.trailing - controlsLeft),
                          height: max(0, size.height - safe.top - safe.bottom))
    }
}
