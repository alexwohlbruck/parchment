import ParchmentKit
import SwiftUI

/// `FloorControl.vue`: the floors of the venue in view, top first, over a button for its outside, in one glass column.
struct FloorControl: View {
    @Environment(MapStore.self) private var map

    var body: some View {
        if let focus = map.indoorFocus, MapEngineStore.shared.current == .ressel, MapSettingsStore.shared.indoorMaps {
            ScrollView {
                VStack(spacing: 0) {
                    ForEach(focus.levels, id: \.level) { floor in
                        button(isOn: floor.level == focus.level, label: Text(verbatim: floor.name)) {
                            Text(verbatim: floor.name)
                                .scaledFont(MapControlMetrics.glyph - 2, weight: .semibold, relativeTo: .body, cap: .xxxLarge)
                                .lineLimit(1)
                                .minimumScaleFactor(0.5)
                                .padding(.horizontal, 2)
                        } action: { map.engine?.showFloor(floor.level) }
                    }
                    Divider().frame(width: 28)
                    button(isOn: focus.level == nil, label: Text("settings.mapSettings.controls.exterior")) {
                        Image(systemName: "building.2")
                            .scaledFont(MapControlMetrics.glyph - 2, weight: .medium, relativeTo: .body, cap: .xxxLarge)
                    } action: { map.engine?.showFloor(nil) }
                }
            }
            .scrollIndicators(.hidden)
            .scrollBounceBehavior(.basedOnSize)
            .frame(width: MapControlMetrics.size)
            .frame(maxHeight: min(CGFloat(focus.levels.count + 1) * MapControlMetrics.size + 1, 6.5 * MapControlMetrics.size))
            .clipShape(.rect(cornerRadius: MapControlMetrics.size / 2))
            .glassEffect(.regular.interactive(), in: .rect(cornerRadius: MapControlMetrics.size / 2))
            .accessibilityElement(children: .contain)
            .accessibilityLabel(focus.name.map { Text(verbatim: $0) } ?? Text("settings.mapSettings.controls.floors"))
            .transition(.opacity)
        }
    }

    private func button(isOn: Bool, label: Text, @ViewBuilder content: () -> some View, action: @escaping () -> Void) -> some View {
        Button(action: action) {
            content()
                .foregroundStyle(isOn ? Theme.primaryForeground : Color.primary)
                .frame(width: MapControlMetrics.size, height: MapControlMetrics.size)
                .background { if isOn { Circle().fill(Theme.primary).padding(4) } }
                .contentShape(.rect)
        }
        .buttonStyle(.plain)
        .hoverEffect(.highlight)
        .accessibilityLabel(label)
        .accessibilityAddTraits(isOn ? .isSelected : [])
    }
}
