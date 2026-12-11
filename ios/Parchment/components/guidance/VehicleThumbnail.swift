import ParchmentKit
import SwiftUI

/// The guidance vehicle in miniature (`VehicleThumbnail.vue`): the arrow disc, a car side-on, or a bike, in its colour.
struct VehicleThumbnail: View {
    let choice: VehicleChoice

    private struct Car {
        var body: String
        var glass: String
        var wheels: [CGFloat]
    }

    private static let cars: [VehicleIndicator: Car] = [
        .hatchback: Car(
            body: "M8 28.5V24c0-1.6 1-2.6 2.6-3l7.4-1.7 6.2-5.2c.8-.6 1.7-1 2.7-1h13.6c1.4 0 2.6.9 3 2.2l2.6 6.4c.5 1.2.9 2.4.9 3.7v3.1z",
            glass: "M20.5 19.4l5-4.3c.4-.3.9-.5 1.4-.5H32v4.8zM34 14.6h5.7c.6 0 1.1.4 1.3.9l1.6 3.9H34z",
            wheels: [16.5, 39.5]),
        .suv: Car(
            body: "M6 29v-5.5c0-1.5 1-2.6 2.4-2.9l7.6-1.7 4.7-6.3c.7-.9 1.7-1.4 2.8-1.4h20.1c1.4 0 2.6 1 2.9 2.4l1.3 6.2c.2.8.2 1.6.2 2.4V29z",
            glass: "M18.8 19.1l4-5.3c.3-.4.8-.6 1.3-.6H31v5.9zM33 13.2h9.5c.6 0 1.1.4 1.2 1l.9 4.7H33z",
            wheels: [15, 41]),
        .pickup: Car(
            body: "M4 29v-5.6c0-1.4.9-2.5 2.3-2.8l6.9-1.6 4.6-5.8c.6-.8 1.6-1.2 2.6-1.2H30c1.1 0 2 .9 2 2V21h18.2c1 0 1.8.8 1.8 1.8V29z",
            glass: "M15.9 19.2l3.8-4.8c.3-.4.7-.6 1.2-.6H29.5v5.4z",
            wheels: [13, 43]),
    ]

    var body: some View {
        Canvas { context, size in
            context.scaleBy(x: size.width / 56, y: size.height / 36)
            draw(in: &context)
        }
        .aspectRatio(56 / 36, contentMode: .fit)
        .accessibilityHidden(true)
    }

    private func draw(in context: inout GraphicsContext) {
        let color = Color(css: choice.color, fallback: .accentColor)
        if choice.indicator == .arrow {
            context.drawLayer { layer in
                layer.addFilter(.shadow(color: .black.opacity(0.2), radius: 1, y: 0.5))
                layer.fill(Path(ellipseIn: CGRect(x: 14, y: 4, width: 28, height: 28)), with: .color(.white))
            }
            context.fill(Path(ellipseIn: CGRect(x: 16.5, y: 6.5, width: 23, height: 23)), with: .color(color))
            context.fill(Path(SVGPath.cgPath("M28 9.5l6 14.5-6-3.3-6 3.3z")),
                         with: .color(Color(css: VehicleIndicators.inkOn(choice.color), fallback: .white)))
        } else if let car = Self.cars[choice.indicator] {
            context.fill(Path(ellipseIn: CGRect(x: 4, y: 29, width: 48, height: 4)), with: .color(.primary.opacity(0.12)))
            let body = Path(SVGPath.cgPath(car.body))
            context.fill(body, with: .color(color))
            context.stroke(body, with: .color(.black.opacity(0.25)), lineWidth: 0.6)
            context.fill(Path(SVGPath.cgPath(car.glass)), with: .color(Color(red: 0.12, green: 0.16, blue: 0.21).opacity(0.85)))
            for x in car.wheels {
                context.fill(Path(ellipseIn: CGRect(x: x - 4.6, y: 23.9, width: 9.2, height: 9.2)), with: .color(Color(white: 0.11)))
                context.fill(Path(ellipseIn: CGRect(x: x - 2, y: 26.5, width: 4, height: 4)), with: .color(Color(white: 0.55)))
            }
        } else {
            context.translateBy(x: 56, y: 0)
            context.scaleBy(x: -1, y: 1)
            context.fill(Path(ellipseIn: CGRect(x: 8, y: 30.4, width: 40, height: 3.2)), with: .color(.primary.opacity(0.12)))
            for x in [16.0, 40.0] {
                context.stroke(Path(ellipseIn: CGRect(x: x - 6.5, y: 18.5, width: 13, height: 13)), with: .color(.primary), lineWidth: 2)
            }
            let round = StrokeStyle(lineWidth: 2.2, lineCap: .round, lineJoin: .round)
            context.stroke(Path(SVGPath.cgPath("M16 25l7-10h11l-7 10zM34 15l6 10M23 15l-1.5-3M35 12.5l-1 2.5")), with: .color(color), style: round)
            context.stroke(Path(SVGPath.cgPath("M22 11.5l10-6.5M32 5l3.5 7")), with: .color(color), style: StrokeStyle(lineWidth: 3.6, lineCap: .round))
            context.fill(Path(ellipseIn: CGRect(x: 31.6, y: 1.2, width: 4.8, height: 4.8)), with: .color(.primary))
        }
    }
}
