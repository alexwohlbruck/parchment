import SwiftUI

/// Maps' 3D button: tilts a flat map back, or flattens a tilted one.
struct PitchControl: View {
    static let tilted = 60.0

    @Environment(MapStore.self) private var map

    var body: some View {
        let flat = map.pitch < 1
        Button { map.tilt(to: flat ? Self.tilted : 0) } label: {
            Text(flat ? "map.controls.show3d" : "map.controls.show2d")
                .font(.system(size: 13, weight: .semibold))
                .monospacedDigit()
                .frame(width: MapControlMetrics.size, height: MapControlMetrics.size)
                .contentShape(.circle)
        }
        .buttonStyle(.plain)
        .glassEffect(.regular.interactive(), in: .circle)
        .help(Text(flat ? "map.controls.tilt3d" : "map.controls.flatten"))
        .accessibilityLabel(Text(flat ? "map.controls.tilt3d" : "map.controls.flatten"))
    }
}
