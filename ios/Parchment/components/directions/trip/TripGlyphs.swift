import ParchmentKit
import SwiftUI

/// A leg's mode, or its line, as a circle on the timeline's rail (`SegmentIcon.vue`).
struct SegmentIcon: View {
    let segment: TimelineSegment
    var size: CGFloat = 28

    var body: some View {
        LucideGlyph(name: TravelModeIcons.segmentIcon(mode: segment.mode, routeType: segment.routeType), size: size / 2)
            .foregroundStyle(segment.lineColor != nil ? Color(css: segment.lineTextColor, fallback: .white) : .white)
            .frame(width: size, height: size)
            .background(Circle().fill(TripRail.color(of: segment)))
    }
}

/// The trip timeline's vertical line, coloured per stretch by the leg it runs along.
enum TripRail {
    static let width: CGFloat = 28
    static let lineWidth: CGFloat = 2

    static func color(of segment: TimelineSegment) -> Color {
        Color(css: TravelModeColors.segmentColor(mode: segment.mode, lineColor: segment.lineColor))
    }

    /// The colour of the nearest leg above or below entry `index` (`railColorAt`, `railStyleAt`).
    static func color<W>(_ entries: [TimelineEntry<W>], at index: Int, below: Bool, segments: [TimelineSegment]) -> Color? {
        let step = below ? 1 : -1
        var j = index + step
        while j >= 0 && j < entries.count {
            if case .segment(let i) = entries[j] { return color(of: segments[i]) }
            j += step
        }
        return nil
    }
}

/// A rail running the height of its row, split around a node `nodeY` points down.
struct RailBackground: View {
    var above: Color?
    var below: Color?
    var nodeY: CGFloat = 18

    var body: some View {
        Canvas { context, size in
            let x = size.width / 2 - TripRail.lineWidth / 2
            if let above {
                context.fill(Path(CGRect(x: x, y: -1, width: TripRail.lineWidth, height: nodeY + 1)), with: .color(above))
            }
            if let below {
                context.fill(Path(CGRect(x: x, y: nodeY, width: TripRail.lineWidth, height: size.height - nodeY + 1)), with: .color(below))
            }
        }
        .frame(width: TripRail.width)
        .accessibilityHidden(true)
    }
}

/// What a stop on the timeline shows: its place's icon, or a hollow ring for an end with none (`WaypointNode.vue`).
struct WaypointNode: View {
    let place: Place?
    var size: CGFloat = 28

    @Environment(\.colorScheme) private var colorScheme

    var body: some View {
        if let place {
            ItemIcon(SearchResults.iconName(place), iconPack: SearchResults.iconPack(place), size: .sm, variant: .solid,
                     customColor: CategoryPaletteStore.shared.color(SearchResults.category(place), dark: colorScheme == .dark),
                     shape: .circle)
                .frame(width: size, height: size)
                .background(Circle().fill(Color(.systemBackground)).padding(-2))
        } else {
            Circle()
                .fill(Color(.systemBackground))
                .strokeBorder(.primary.opacity(0.6), lineWidth: 2)
                .frame(width: 16, height: 16)
                .frame(width: size, height: size)
        }
    }
}
