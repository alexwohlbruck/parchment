import SwiftUI

/// A turn's arrow from `ManeuverIcon`'s path data, so it matches the web and guidance's banner (`ManeuverIcon.vue`).
struct ManeuverIconView: View {
    let kind: ManeuverKind
    var exit: Int?
    var size: CGFloat = 24

    var body: some View {
        let glyph = ManeuverIcon.glyph(kind)
        Canvas { context, canvas in
            let scale = canvas.width / 24
            let transform = glyph.mirrored
                ? CGAffineTransform(a: -scale, b: 0, c: 0, d: scale, tx: canvas.width, ty: 0)
                : CGAffineTransform(scaleX: scale, y: scale)
            let style = StrokeStyle(lineWidth: ManeuverIcon.stroke * scale, lineCap: .round, lineJoin: .round)
            if let faint = glyph.faint {
                context.drawLayer { layer in
                    layer.opacity = ManeuverIcon.faintOpacity
                    layer.stroke(Path(SVGPath.cgPath(faint)).applying(transform), with: .foreground, style: style)
                }
            }
            context.stroke(Path(SVGPath.cgPath(glyph.d)).applying(transform), with: .foreground, style: style)
            if kind == .roundabout, let exit {
                context.draw(Text(verbatim: String(exit)).font(.system(size: 5 * scale, weight: .bold)),
                             at: CGPoint(x: 12 * scale, y: 10 * scale))
            }
        }
        .frame(width: size, height: size)
        .accessibilityHidden(true)
    }
}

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
