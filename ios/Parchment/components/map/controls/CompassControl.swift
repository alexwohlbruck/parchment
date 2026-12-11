import ParchmentKit
import SwiftUI

/// Maps' compass: a glass disc that leans back with the map's pitch while its face turns with the bearing. Tap to face north and flatten; drag to
/// rotate and tilt (`CompassControl.vue`).
struct CompassControl: View {
    private static let size: CGFloat = 44
    private static let hideDelay: Duration = .milliseconds(1500)
    /// Degrees of bearing and pitch per point dragged.
    private static let dragGain = 0.5
    private static let maxTilt = 60.0
    /// The coin's edge at the 60° cap; it scales with sin(pitch) down to a hairline. Liquid Glass doesn't follow a 3D
    /// transform, so the lean is drawn as an ellipse with its side wall below rather than a `rotation3DEffect`.
    private static let edge: CGFloat = 7
    private static let hairline: CGFloat = 0.5

    /// A specular highlight along the face's far lip, so it reads as a raised disc.
    private static let lip = LinearGradient(colors: [.white.opacity(0.7), .white.opacity(0)], startPoint: .top, endPoint: .center)

    private let map = MapStore.shared
    private let settings = MapSettingsStore.shared
    @Environment(\.isNarrowWindow) private var narrow
    @State private var shown = MapStore.shared.isRotatedOrPitched
    @State private var dragStart: (bearing: Double, pitch: Double)?

    var body: some View {
        ZStack {
            if visible { dial.transition(.opacity) }
        }
        .frame(width: Self.size, height: Self.size)
        .animation(.easeInOut(duration: 0.25), value: visible)
        .task(id: map.isRotatedOrPitched || dragStart != nil) {
            if map.isRotatedOrPitched || dragStart != nil {
                shown = true
            } else {
                try? await Task.sleep(for: Self.hideDelay)
                if !Task.isCancelled { shown = false }
            }
        }
    }

    /// Glass inside the controls' container ignores opacity, so the hidden compass leaves the tree.
    private var dial: some View {
        let tilt = min(map.pitch, Self.maxTilt) * .pi / 180
        let squash = cos(tilt)
        let lean = sin(tilt)
        let thickness = max(Self.hairline, Self.edge * lean / sin(Self.maxTilt * .pi / 180))
        return CompassDial(north: t("map.controls.compassNorth"))
            .rotationEffect(.degrees(-map.bearing))
            .frame(width: Self.size, height: Self.size)
            .scaleEffect(x: 1, y: squash)
            .frame(width: Self.size, height: Self.size * squash)
            .glassEffect(.regular.interactive(), in: .ellipse)
            .overlay(Ellipse().strokeBorder(Self.lip, lineWidth: 1).opacity(lean > 0 ? 1 : 0.4))
            .background(alignment: .top) {
                ZStack(alignment: .top) {
                    Ellipse()
                        .fill(.black.opacity(0.14 + 0.12 * lean))
                        .frame(width: Self.size, height: Self.size * squash)
                        .offset(y: 1 + thickness)
                        .blur(radius: 2 + 2 * lean)
                    CoinEdge(faceHeight: Self.size * squash, thickness: thickness)
                        .frame(width: Self.size, height: Self.size * squash + thickness)
                }
            }
        .frame(width: Self.size, height: Self.size)
        .contentShape(.circle)
        .hoverEffect(.lift)
        .help(Text("map.controls.resetNorth"))
        .onTapGesture { map.resetNorth() }
        .gesture(drag)
        .accessibilityElement()
        .accessibilityLabel(Text("map.controls.resetNorth"))
        .accessibilityInputLabels([Text("map.controls.resetNorth"), Text("settings.mapSettings.controls.compass")])
        .accessibilityAddTraits(.isButton)
        .accessibilityShowsLargeContentViewer {
            Image(systemName: "location.north.line")
            Text("map.controls.resetNorth")
        }
        .accessibilityAction { map.resetNorth() }
    }

    private var visible: Bool {
        switch CompactWidth.compassVisibility(settings.compass, narrow: narrow) {
        case .always: true
        case .whileRotating: shown
        case .never: false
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

/// The coin's side wall: the band between the face's near half and the same curve `thickness` lower, shaded lighter at
/// the lip and darker below, with fine reeding.
private struct CoinEdge: View {
    let faceHeight: CGFloat
    let thickness: CGFloat

    private static let top = Color(light: Color(white: 0.84), dark: Color(white: 0.36))
    private static let bottom = Color(light: Color(white: 0.6), dark: Color(white: 0.12))
    private static let reeds = 28

    var body: some View {
        Canvas { context, size in
            let rx = size.width / 2, ry = faceHeight / 2
            let cy = ry
            let curve = { (x: CGFloat) in cy + ry * sqrt(max(0, 1 - pow((x - rx) / rx, 2))) }
            var band = Path()
            band.move(to: CGPoint(x: 0, y: cy))
            for i in 0...48 {
                let x = size.width * CGFloat(i) / 48
                band.addLine(to: CGPoint(x: x, y: curve(x)))
            }
            for i in (0...48).reversed() {
                let x = size.width * CGFloat(i) / 48
                band.addLine(to: CGPoint(x: x, y: curve(x) + thickness))
            }
            band.closeSubpath()
            context.fill(band, with: .linearGradient(Gradient(colors: [Self.top, Self.bottom]),
                                                    startPoint: CGPoint(x: 0, y: cy), endPoint: CGPoint(x: 0, y: size.height)))
            guard thickness > 2 else { return }
            var reeding = Path()
            for i in 1..<Self.reeds {
                let angle = Double.pi * Double(i) / Double(Self.reeds)
                let x = rx - rx * CGFloat(cos(angle))
                reeding.move(to: CGPoint(x: x, y: curve(x) + 0.5))
                reeding.addLine(to: CGPoint(x: x, y: curve(x) + thickness - 0.5))
            }
            context.stroke(reeding, with: .color(.black.opacity(0.12)), lineWidth: 0.5)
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
