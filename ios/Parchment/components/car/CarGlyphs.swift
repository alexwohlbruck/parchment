import ParchmentKit
import UIKit

/// The phone banner's maneuver arrow and lane strip as images for CarPlay's maneuver cards, drawn white for the
/// guidance green the cards sit on.
enum CarGlyphs {
    static func maneuver(_ kind: ManeuverKind, exit: Int? = nil, roundabout: RoundaboutShape? = nil, drivingSide: DrivingSide = .right,
                         size: CGFloat = 48) -> UIImage {
        let glyph = ManeuverIcon.glyph(kind, roundabout: roundabout, drivingSide: drivingSide)
        return UIGraphicsImageRenderer(size: CGSize(width: size, height: size)).image { context in
            let cg = context.cgContext
            let scale = size / 24
            transform(cg, mirrored: glyph.mirrored, scale: scale, width: size)
            cg.setLineWidth(ManeuverIcon.stroke)
            cg.setLineCap(.round)
            cg.setLineJoin(.round)
            if let faint = glyph.faint {
                cg.setStrokeColor(UIColor.white.withAlphaComponent(ManeuverIcon.faintOpacity).cgColor)
                cg.addPath(SVGPath.cgPath(faint))
                cg.strokePath()
            }
            cg.setStrokeColor(UIColor.white.cgColor)
            cg.addPath(SVGPath.cgPath(glyph.d))
            cg.strokePath()
            cg.restoreGState()
            guard kind == .roundabout, let exit else { return }
            let text = NSAttributedString(string: String(exit), attributes: [
                .font: UIFont.systemFont(ofSize: 5 * scale, weight: .bold), .foregroundColor: UIColor.white,
            ])
            let bounds = text.size()
            text.draw(at: CGPoint(x: glyph.label.x * scale - bounds.width / 2, y: glyph.label.y * scale - bounds.height / 2))
        }
    }

    /// One lane per slot, the arrows the maneuver uses bright and the rest dimmed, as `LaneStrip`.
    static func lanes(_ plan: LanePlan, kind: ManeuverKind, height: CGFloat = 40) -> UIImage {
        let lanes = max(plan.lanes.count, 1)
        let size = CGSize(width: height * CGFloat(lanes), height: height)
        return UIGraphicsImageRenderer(size: size).image { context in
            let cg = context.cgContext
            let scale = height / 24
            for (index, lane) in plan.lanes.enumerated() {
                for stroke in LaneGlyph.laneStrokes(lane, kind) {
                    cg.saveGState()
                    cg.translateBy(x: CGFloat(index) * height, y: 0)
                    transform(cg, mirrored: stroke.mirrored, scale: scale, width: height)
                    cg.setLineWidth(2.6)
                    cg.setLineCap(.round)
                    cg.setLineJoin(.round)
                    cg.setStrokeColor(UIColor.white.withAlphaComponent(stroke.lit ? 1 : 0.3).cgColor)
                    cg.addPath(SVGPath.cgPath(stroke.d))
                    cg.strokePath()
                    cg.restoreGState()
                    cg.restoreGState()
                }
            }
        }
    }

    /// Saves the state and scales a 24-unit drawing into `width`, flipped for left-hand arrows.
    private static func transform(_ cg: CGContext, mirrored: Bool, scale: CGFloat, width: CGFloat) {
        cg.saveGState()
        if mirrored {
            cg.translateBy(x: width, y: 0)
            cg.scaleBy(x: -scale, y: scale)
        } else {
            cg.scaleBy(x: scale, y: scale)
        }
    }
}
