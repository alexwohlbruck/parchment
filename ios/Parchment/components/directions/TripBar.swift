import ParchmentKit
import SwiftUI

/// One trip on the shared time axis, as `TripBar.vue`: rides as capsules in their colour with a bullet or icon at
/// their start, walks as ticks, waits as dots, a hollow start and a solid end.
struct TripBar: View {
    let trip: TripOption
    /// Points from the axis start to this trip's start and end.
    let start: CGFloat
    let end: CGFloat
    /// The live marker, in points from this bar's start; bullets keep clear of it.
    var marker: CGFloat? = nil

    static let height: CGFloat = 28

    var body: some View {
        let width = max(end - start, 1)
        let walkingOnly = trip.segments.allSatisfy { $0.mode == "walking" }
        let scale = TripBarScale.scale(trip.barSegments, start: trip.startTime, end: trip.endTime, width: Double(width))
        ZStack(alignment: .topLeading) {
            Canvas { context, size in
                let mid = size.height / 2
                context.fill(Path(CGRect(x: 0, y: mid - 0.5, width: size.width, height: 1)), with: .color(.secondary.opacity(0.25)))
                for segment in trip.segments {
                    let x0 = CGFloat(scale(segment.startTime))
                    let x1 = CGFloat(scale(segment.endTime))
                    if segment.mode != "walking" || walkingOnly {
                        let rect = CGRect(x: x0, y: mid - 4, width: max(x1 - x0, 4), height: 8)
                        context.fill(Path(roundedRect: rect, cornerRadius: 4), with: .color(color(segment)))
                    } else {
                        drawWalk(segment, from: x0, to: x1, mid: mid, in: &context)
                    }
                }
                let startDot = CGRect(x: -5, y: mid - 5, width: 10, height: 10)
                context.fill(Path(ellipseIn: startDot), with: .color(Color(.systemBackground)))
                context.stroke(Path(ellipseIn: startDot.insetBy(dx: 1, dy: 1)), with: .color(.secondary), lineWidth: 2)
                let endDot = CGRect(x: size.width - 5, y: mid - 5, width: 10, height: 10)
                context.fill(Path(ellipseIn: endDot), with: .color(.white))
                context.fill(Path(ellipseIn: endDot.insetBy(dx: 1.5, dy: 1.5)), with: .color(Theme.primary))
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

    /// A tick a minute (fewer when they'd touch), then the wait folded onto the walk's end as dots.
    private func drawWalk(_ segment: TimelineSegment, from x0: CGFloat, to x1: CGFloat, mid: CGFloat, in context: inout GraphicsContext) {
        let wait = segment.waitSeconds ?? 0
        let walkEnd = wait >= 30 && segment.duration > 0 ? x0 + (x1 - x0) * CGFloat(1 - wait / segment.duration) : x1
        let tick = Color.secondary.opacity(0.6)
        let minutes = max(1, Int((TripDisplay.movingDuration(duration: segment.duration, waitSeconds: segment.waitSeconds) / 60).rounded()))
        let span = walkEnd - x0
        let count = max(1, min(minutes, Int(span / 5)))
        for i in 0..<count {
            let x = x0 + span * (CGFloat(i) + 0.5) / CGFloat(count)
            context.fill(Path(roundedRect: CGRect(x: x - 1.25, y: mid - 4.5, width: 2.5, height: 9), cornerRadius: 1.25), with: .color(tick))
        }
        guard walkEnd < x1 else { return }
        let dots = max(1, min(Int(wait / 60), Int((x1 - walkEnd) / 5)))
        for i in 0..<dots {
            let x = walkEnd + (x1 - walkEnd) * (CGFloat(i) + 0.5) / CGFloat(dots)
            context.fill(Path(ellipseIn: CGRect(x: x - 1.25, y: mid - 1.25, width: 2.5, height: 2.5)), with: .color(tick))
        }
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
