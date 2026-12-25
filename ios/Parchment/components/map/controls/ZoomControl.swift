import SwiftUI
import ParchmentKit

/// `ZoomControl.vue`: zoom in over zoom out in one glass capsule split by a hairline, as Maps' zoom buttons.
struct ZoomControl: View {
    @Environment(MapStore.self) private var map

    var body: some View {
        VStack(spacing: 0) {
            button("plus", label: "map.controls.zoomIn") { map.zoom(by: 1) }
            if !AppPlatform.isMac { Divider().frame(width: 28) }
            button("minus", label: "map.controls.zoomOut") { map.zoom(by: -1) }
        }
        .glassEffect(.regular.interactive(), in: .capsule)
    }

    private func button(_ systemImage: String, label: LocalizedStringKey, action: @escaping () -> Void) -> some View {
        Button(action: action) {
            Image(systemName: systemImage)
                .scaledFont(MapControlMetrics.glyph, weight: .medium, relativeTo: .body, cap: .xxxLarge)
                .frame(minWidth: MapControlMetrics.size, minHeight: MapControlMetrics.size)
                .contentShape(.rect)
        }
        .buttonStyle(.plain)
        .hoverEffect(.highlight)
        .contentShape(.hoverEffect, .capsule)
        .help(Text(label))
        .accessibilityLabel(Text(label))
        .accessibilityShowsLargeContentViewer {
            Image(systemName: systemImage)
            Text(label)
        }
    }
}
