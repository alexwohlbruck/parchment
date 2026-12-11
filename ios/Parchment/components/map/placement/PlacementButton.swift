import SwiftUI

/// The button that places a point at the crosshair (Google Maps' Add point), centred just above whatever covers the
/// bottom of the map.
struct PlacementButton: View {
    let title: LocalizedStringKey
    var systemImage = "plus"
    var enabled = true
    /// How much of the screen's bottom the sheet or card covers.
    let bottomCover: CGFloat
    let action: () -> Void

    var body: some View {
        Button(action: action) {
            Label(title, systemImage: systemImage)
                .font(.subheadline.weight(.semibold))
                .padding(.horizontal, 4)
                .frame(minHeight: 32)
        }
        .buttonStyle(.glassProminent)
        .buttonBorderShape(.capsule)
        .disabled(!enabled)
        .padding(.bottom, max(bottomCover, 0) + 12)
        .frame(maxWidth: .infinity, maxHeight: .infinity, alignment: .bottom)
        .transition(.opacity)
    }
}

/// `PlacementButton` while a surface places by crosshair and enough map shows to aim at, just above the content sheet
/// and whatever else (`aboveSheet`) covers the bottom of the map.
struct MapPlacementButton: View {
    @Environment(MapStore.self) private var map
    let shown: Bool
    var title: LocalizedStringKey = "measure.addPoint"
    var systemImage = "plus"
    var enabled = true
    var aboveSheet: CGFloat = 0
    let action: () -> Void

    var body: some View {
        Group {
            if visible {
                PlacementButton(title: title, systemImage: systemImage, enabled: enabled,
                                bottomCover: map.screenHeight - map.visibleArea.maxY + aboveSheet, action: action)
            }
        }
        .animation(.smooth, value: visible)
    }

    private var visible: Bool { shown && !map.isMapMostlyHidden }
}
