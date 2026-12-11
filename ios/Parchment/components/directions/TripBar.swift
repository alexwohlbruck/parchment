import ParchmentKit
import SwiftUI

/// One trip on the shared time axis, as `TripBar.vue`: rides as capsules in their colour with a bullet or icon at
/// their start, walks as a faint dashed track, waits as the bare hairline, and matching rings at the ends.
struct TripBar: View {
    let trip: TripOption
    /// Points from the axis start to this trip's start and end.
    let start: CGFloat
    let end: CGFloat
    /// The live marker, in points from this bar's start; bullets keep clear of it and what lies past it is veiled.
    var marker: CGFloat? = nil
    /// What the bar sits on: fills the end rings and the veil.
    var background = Color(.systemBackground)

    static let height: CGFloat = 28

    var body: some View {
        let width = max(end - start, 1)
        let walkingOnly = trip.segments.allSatisfy { $0.mode == "walking" }
        let scale = TripBarScale.scale(trip.barSegments, start: trip.startTime, end: trip.endTime, width: Double(width))
        ZStack(alignment: .topLeading) {
            Canvas { context, size in
                let mid = size.height / 2
                context.fill(Path(CGRect(x: 0, y: mid - 0.5, width: size.width, height: 1)), with: .color(.secondary.opacity(0.25)))
                let rides = trip.segments.filter { $0.mode != "walking" || walkingOnly }
                for segment in trip.segments where segment.mode == "walking" && !walkingOnly {
                    drawWalk(segment, from: CGFloat(scale(segment.startTime)), to: CGFloat(scale(segment.endTime)), mid: mid, in: &context)
                }
                for segment in rides {
                    let x0 = CGFloat(scale(segment.startTime))
                    let rect = CGRect(x: x0, y: mid - 3, width: max(CGFloat(scale(segment.endTime)) - x0, 4), height: 6)
                    context.fill(Path(roundedRect: rect, cornerRadius: 3), with: .color(color(segment)))
                }
                for x in [0, size.width] {
                    let dot = CGRect(x: x - 5, y: mid - 5, width: 10, height: 10)
                    context.fill(Path(ellipseIn: dot), with: .color(background))
                    context.stroke(Path(ellipseIn: dot.insetBy(dx: 1, dy: 1)), with: .color(.secondary), lineWidth: 1.5)
                }
                if let marker {
                    context.fill(Path(CGRect(x: marker, y: 0, width: size.width + 5 - marker, height: size.height)), with: .color(background.opacity(0.55)))
                }
            }
            ForEach(trip.segments.filter { $0.mode != "walking" || walkingOnly }) { segment in
                RideBadgeLayout(start: CGFloat(scale(segment.startTime)), end: CGFloat(scale(segment.endTime)), marker: marker) {
                    badge(segment)
                }
                .frame(width: width, height: Self.height)
            }
        }
        .frame(width: width, height: Self.height)
        .offset(x: start)
        .frame(maxWidth: .infinity, alignment: .leading)
        .accessibilityHidden(true)
    }

    @ViewBuilder
    private func badge(_ segment: TimelineSegment) -> some View {
        if segment.mode == "transit", let line = segment.lineName?.nilIfEmpty {
            RouteBullet(label: line, color: segment.lineColor, textColor: segment.lineTextColor, shape: segment.lineShape)
        } else {
            LucideGlyph(name: TravelModeIcons.segmentIcon(mode: segment.mode, routeType: segment.routeType), size: 11)
                .foregroundStyle(.white)
                .frame(width: 18, height: 18)
                .background(Circle().fill(color(segment)))
        }
    }

    private func color(_ segment: TimelineSegment) -> Color {
        Color(css: TravelModeColors.segmentColor(mode: segment.mode, lineColor: segment.lineColor))
    }

    /// The walk as a faint dashed track, stopping where a wait folded onto its end begins.
    private func drawWalk(_ segment: TimelineSegment, from x0: CGFloat, to x1: CGFloat, mid: CGFloat, in context: inout GraphicsContext) {
        let wait = segment.waitSeconds ?? 0
        let walkEnd = wait >= 30 && segment.duration > 0 ? x0 + (x1 - x0) * CGFloat(1 - wait / segment.duration) : x1
        var path = Path()
        path.move(to: CGPoint(x: x0, y: mid))
        path.addLine(to: CGPoint(x: walkEnd, y: mid))
        context.stroke(path, with: .color(.secondary.opacity(0.5)), style: StrokeStyle(lineWidth: 2, dash: [3, 3]))
    }
}

/// Places a ride's bullet from its boarding point, clear of the live marker (`TripStrip.badgeLeading`).
private struct RideBadgeLayout: Layout {
    let start: CGFloat
    let end: CGFloat
    let marker: CGFloat?

    func sizeThatFits(proposal: ProposedViewSize, subviews: Subviews, cache: inout ()) -> CGSize {
        proposal.replacingUnspecifiedDimensions()
    }

    func placeSubviews(in bounds: CGRect, proposal: ProposedViewSize, subviews: Subviews, cache: inout ()) {
        guard let badge = subviews.first else { return }
        let size = badge.sizeThatFits(.unspecified)
        guard let leading = TripStrip.badgeLeading(rideStart: start, rideEnd: end, width: size.width, marker: marker.map(Double.init)) else {
            badge.place(at: CGPoint(x: -10_000, y: 0), proposal: .zero)
            return
        }
        badge.place(at: CGPoint(x: bounds.minX + leading, y: bounds.midY), anchor: .leading, proposal: ProposedViewSize(size))
    }
}
