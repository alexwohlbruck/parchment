import SwiftUI

/// Maps' compass: a glass disc that leans back with the map's pitch while its face turns with the bearing. Tap to face north and flatten; drag to
/// rotate and tilt (`CompassControl.vue`).
struct CompassControl: View {
    private static let size: CGFloat = 44
    private static let hideDelay: Duration = .milliseconds(1500)
    /// Degrees of bearing and pitch per point dragged.
    private static let dragGain = 0.5
    private static let maxTilt = 60.0
    /// The disc's edge, seen on the near side as it leans back with the map. Liquid Glass doesn't follow a 3D
    /// transform, so the lean is drawn as an ellipse rather than a `rotation3DEffect`.
    private static let thickness: CGFloat = 3
    private static let rim = Color(light: .black.opacity(0.22), dark: .black.opacity(0.55))

    private let map = MapStore.shared
    @State private var shown = MapStore.shared.isRotatedOrPitched
    @State private var dragStart: (bearing: Double, pitch: Double)?
    @Environment(\.accessibilityReduceMotion) private var reduceMotion

    var body: some View {
        let tilt = min(map.pitch, Self.maxTilt) * .pi / 180
        let squash = cos(tilt)
        ZStack {
            Ellipse()
                .fill(Self.rim)
                .frame(width: Self.size, height: Self.size * squash)
                .offset(y: Self.thickness * sin(tilt))
            CompassDial(north: t("map.controls.compassNorth"))
                .rotationEffect(.degrees(-map.bearing))
                .frame(width: Self.size, height: Self.size)
                .scaleEffect(x: 1, y: squash)
                .frame(width: Self.size, height: Self.size * squash)
                .glassEffect(.regular.interactive(), in: .ellipse)
        }
        .shadow(color: .black.opacity(0.18), radius: 3 + 2 * sin(tilt), y: 1 + 4 * sin(tilt))
        .frame(width: Self.size, height: Self.size)
        .contentShape(.circle)
        .onTapGesture { map.resetNorth() }
        .gesture(drag)
        .accessibilityElement()
        .accessibilityLabel(Text("map.controls.resetNorth"))
        .accessibilityAddTraits(.isButton)
        .accessibilityAction { map.resetNorth() }
        .accessibilityHidden(!shown)
        .allowsHitTesting(shown)
        .scaleEffect(shown || reduceMotion ? 1 : 0.6)
        .opacity(shown ? 1 : 0)
        .animation(.smooth(duration: 0.25), value: shown)
        .task(id: map.isRotatedOrPitched || dragStart != nil) {
            if map.isRotatedOrPitched || dragStart != nil {
                shown = true
            } else {
                try? await Task.sleep(for: Self.hideDelay)
                if !Task.isCancelled { shown = false }
            }
        }
    }

    private var drag: some Gesture {
        DragGesture(minimumDistance: 4)
            .onChanged { value in
                let start = dragStart ?? (map.bearing, map.pitch)
                dragStart = start
                map.orient(bearing: start.bearing + value.translation.width * Self.dragGain,
                           pitch: start.pitch - value.translation.height * Self.dragGain)
            }
            .onEnded { _ in
                dragStart = nil
                map.snapRotation()
            }
    }
}

/// The dial's face, north up: a ring of ticks, longer at the cardinals, a red pointer over north and the N.
private struct CompassDial: View {
    let north: String

    var body: some View {
        Canvas { context, size in
            let center = CGPoint(x: size.width / 2, y: size.height / 2)
            let outer = min(size.width, size.height) / 2 - 4
            for i in 0..<24 where i != 0 {
                let cardinal = i % 6 == 0
                let angle = Double(i) * .pi / 12
                let length: CGFloat = cardinal ? 4 : 2.5
                var tick = Path()
                tick.move(to: point(center, outer, angle))
                tick.addLine(to: point(center, outer - length, angle))
                context.stroke(tick, with: .style(cardinal ? .primary : .secondary), lineWidth: cardinal ? 1.5 : 1)
            }
            var pointer = Path()
            pointer.move(to: CGPoint(x: center.x, y: center.y - outer - 1))
            pointer.addLine(to: CGPoint(x: center.x + 3.5, y: center.y - outer + 5))
            pointer.addLine(to: CGPoint(x: center.x - 3.5, y: center.y - outer + 5))
            pointer.closeSubpath()
            context.fill(pointer, with: .color(.red))
            context.draw(Text(verbatim: north).font(.system(size: 13, weight: .bold)).foregroundStyle(.primary),
                         at: CGPoint(x: center.x, y: center.y + 1))
        }
    }

    private func point(_ center: CGPoint, _ radius: CGFloat, _ angle: Double) -> CGPoint {
        CGPoint(x: center.x + radius * sin(angle), y: center.y - radius * cos(angle))
    }
}
