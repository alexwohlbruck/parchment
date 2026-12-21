import SwiftUI

/// A turn's arrow from `ManeuverIcon`'s path data, so it matches the web and guidance's banner (`ManeuverIcon.vue`).
public struct ManeuverIconView: View {
    public let kind: ManeuverKind
    public var exit: Int?
    public var roundabout: RoundaboutShape?
    public var drivingSide: DrivingSide
    public var size: CGFloat = 24

    public init(kind: ManeuverKind, exit: Int? = nil, roundabout: RoundaboutShape? = nil, drivingSide: DrivingSide = .right, size: CGFloat = 24) {
        self.kind = kind
        self.exit = exit
        self.roundabout = roundabout
        self.drivingSide = drivingSide
        self.size = size
    }

    /// A step's arrow on its route: roundabouts drawn to their shape, U-turns the way the traffic swings.
    public init(step: NavStep, on route: NavRoute, size: CGFloat = 24) {
        self.init(kind: step.instruction.kind, exit: step.instruction.exitNumber, roundabout: Roundabouts.shape(route, step),
                  drivingSide: route.drivingSide, size: size)
    }

    public var body: some View {
        let glyph = ManeuverIcon.glyph(kind, roundabout: roundabout, drivingSide: drivingSide)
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
                             at: CGPoint(x: glyph.label.x * scale, y: glyph.label.y * scale))
            }
        }
        .frame(width: size, height: size)
        .accessibilityHidden(true)
    }
}
