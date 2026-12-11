import SwiftUI

/// `RegionFrame.vue`: the square an area is framed with, fixed on screen over a dimmed map while Save an area shows.
struct RegionFrame: View {
    /// The square covers this share of the shorter side of the visible map.
    static let sideFraction: CGFloat = 0.8

    private let store = OfflineStore.shared
    @Environment(MapStore.self) private var map

    /// The square in screen points, centred in the map the sheet and status bar leave visible.
    static func square(in area: CGRect) -> CGRect {
        let side = max(0, min(area.width, area.height) * sideFraction)
        return CGRect(x: area.midX - side / 2, y: area.midY - side / 2, width: side, height: side)
    }

    var body: some View {
        if let frame = store.frame {
            let square = Self.square(in: map.visibleArea)
            Canvas { context, size in
                var path = Path(CGRect(origin: .zero, size: size))
                path.addPath(Path(roundedRect: square, cornerRadius: 16, style: .continuous))
                context.fill(path, with: .color(.black.opacity(0.35)), style: FillStyle(eoFill: true))
                context.stroke(Path(roundedRect: square.insetBy(dx: 1, dy: 1), cornerRadius: 15, style: .continuous),
                               with: .color(frame.tooLarge ? .red : .white), lineWidth: 2)
            }
            .allowsHitTesting(false)
            .animation(.smooth, value: frame.tooLarge)
            .accessibilityHidden(true)
        }
    }
}
