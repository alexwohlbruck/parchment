import SwiftUI

/// The approach lanes under a maneuver (`LaneStrip.vue`): the lanes to use bright, the rest dimmed.
public struct LaneStrip: View {
    let plan: LanePlan
    let kind: ManeuverKind
    let laneSize: CGFloat

    public init(plan: LanePlan, kind: ManeuverKind, laneSize: CGFloat = 40) {
        self.plan = plan
        self.kind = kind
        self.laneSize = laneSize
    }

    public var body: some View {
        HStack(spacing: 2) {
            ForEach(Array(plan.lanes.enumerated()), id: \.offset) { _, lane in
                Canvas { context, canvas in
                    let scale = canvas.width / 24
                    let style = StrokeStyle(lineWidth: 2.6 * scale, lineCap: .round, lineJoin: .round)
                    for stroke in LaneGlyph.laneStrokes(lane, kind) {
                        let transform = stroke.mirrored
                            ? CGAffineTransform(a: -scale, b: 0, c: 0, d: scale, tx: canvas.width, ty: 0)
                            : CGAffineTransform(scaleX: scale, y: scale)
                        context.stroke(Path(SVGPath.cgPath(stroke.d)).applying(transform),
                                       with: .color(.white.opacity(stroke.lit ? 1 : 0.3)), style: style)
                    }
                }
                .frame(width: laneSize, height: laneSize)
            }
        }
        .accessibilityElement()
        .accessibilityLabel(t("guidance.lanes.label"))
    }
}
