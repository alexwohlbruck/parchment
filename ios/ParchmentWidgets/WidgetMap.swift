import ParchmentKit
import SwiftUI
import UIKit
import WidgetKit

/// A map snapshot the app drew (Around you's maps), for any widget that shows the surroundings.
struct WidgetMapImage {
    let snapshot: MapSnapshot
    let image: UIImage

    init?(_ maps: [String: MapSnapshot], family: String, dark: Bool) {
        guard let snapshot = maps[MapSnapshot.key(family, dark: dark)],
              let image = AppGroup.read(snapshot.file).flatMap({ UIImage(data: $0, scale: family == "large" ? 2 : 3) })
        else { return nil }
        self.snapshot = snapshot
        self.image = image
    }

    /// Where a point falls in a view of `size` showing the whole image.
    func point(_ coordinates: Coordinates, in size: CGSize) -> CGPoint {
        let p = snapshot.frame.position(coordinates)
        return CGPoint(x: p.x * size.width, y: p.y * size.height)
    }

    var credit: MapCredit { MapCredit(text: snapshot.attribution ?? WidgetAttribution.fallback) }
}

/// The map's providers in small type in the bottom-trailing corner, shortened to OpenStreetMap alone where the whole
/// line won't fit. Overlays keep out of the strip it sits in.
struct MapCredit: View {
    static let height: CGFloat = 16

    let text: String
    var trailing: CGFloat = 14

    var body: some View {
        ViewThatFits(in: .horizontal) {
            line(text)
            line(WidgetAttribution.fallback)
        }
        .padding(.trailing, trailing)
        .padding(.bottom, 3)
        .frame(maxWidth: .infinity, maxHeight: .infinity, alignment: .bottomTrailing)
    }

    private func line(_ text: String) -> some View {
        Text(verbatim: text)
            .font(.system(size: 8, weight: .medium)).lineLimit(1).fixedSize()
            .foregroundStyle(.secondary)
            .padding(.horizontal, 4).padding(.vertical, 1)
            .background(.thinMaterial, in: .capsule)
    }
}

/// The user's position on a map snapshot.
struct PositionDot: View {
    var body: some View {
        Circle().fill(Color.blue).frame(width: 14, height: 14)
            .overlay { Circle().strokeBorder(.white, lineWidth: 2.5) }
            .shadow(color: .black.opacity(0.25), radius: 2)
    }
}
