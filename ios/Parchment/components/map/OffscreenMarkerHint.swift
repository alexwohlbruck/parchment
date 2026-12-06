import SwiftUI

/// While the selected pin is outside the visible map, a button on the visible area's edge points at it and frames
/// the place again, as `OffscreenMarkerHint.vue`.
struct OffscreenMarkerHint: View {
    private static let edgeInset: CGFloat = 36
    private static let size: CGFloat = 44
    /// `SELECTED_MARKER_COLOR`, the pin's own fill.
    private static let pinColor = Color(red: 0x25 / 255, green: 0x63 / 255, blue: 0xEB / 255)

    private let map = MapStore.shared

    var body: some View {
        let hint = map.selectedPlacePoint.flatMap { EdgeHint.hint(for: $0, in: map.visibleArea, inset: Self.edgeInset) }
        ZStack(alignment: .topLeading) {
            if let hint {
                button(angle: hint.angle)
                    .offset(x: hint.point.x - Self.size / 2, y: hint.point.y - Self.size / 2)
                    .transition(.opacity)
            }
        }
        .frame(maxWidth: .infinity, maxHeight: .infinity, alignment: .topLeading)
        .animation(.easeInOut(duration: 0.15), value: hint == nil)
    }

    private func button(angle: Double) -> some View {
        Button { PlaceService.shared.returnToPlace() } label: {
            ZStack {
                RoundedRectangle(cornerRadius: 2)
                    .fill(.white)
                    .frame(width: 12, height: 12)
                    .rotationEffect(.degrees(45))
                    .shadow(color: .black.opacity(0.2), radius: 3, y: 2)
                    .offset(x: Self.size / 2 - 2)
                    .rotationEffect(.radians(angle))
                Circle()
                    .fill(Self.pinColor)
                    .overlay(Circle().strokeBorder(.white, lineWidth: 3))
                    .overlay(LucideGlyph(name: "MapPin", size: 20).foregroundStyle(.white))
                    .shadow(color: .black.opacity(0.2), radius: 3, y: 2)
            }
            .frame(width: Self.size, height: Self.size)
            .contentShape(.circle)
        }
        .buttonStyle(HintPressStyle())
        .accessibilityLabel(Text("map.returnToPlace"))
    }
}

private struct HintPressStyle: ButtonStyle {
    func makeBody(configuration: Configuration) -> some View {
        configuration.label.scaleEffect(configuration.isPressed ? 0.95 : 1)
    }
}
