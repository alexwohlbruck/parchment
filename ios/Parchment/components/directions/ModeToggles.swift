import SwiftUI
import ParchmentKit

/// All modes, then walking, cycling, transit and driving, as `ModeToggles.vue`: a multi-select segmented row on a glass
/// capsule, each mode's travel time under its icon for premium users.
struct ModeToggles: View {
    let selection: [String]
    let showsTimes: Bool
    let time: (String) -> TravelTime
    let onChange: ([String]) -> Void

    var body: some View {
        HStack(spacing: 2) {
            button(SelectedMode.multi, isOn: selection.isEmpty) { onChange([]) }
            Divider().frame(height: 24).padding(.horizontal, 2)
            ForEach(ModeSelection.pickableModes, id: \.self) { mode in
                button(mode, isOn: selection.contains(mode)) { onChange(ModeSelection.toggle(selection, mode)) }
            }
        }
        .padding(4)
        .glassEffect(.regular, in: .capsule)
        .animation(.smooth, value: selection)
        .sensoryFeedback(.selection, trigger: selection)
    }

    private func button(_ mode: String, isOn: Bool, action: @escaping () -> Void) -> some View {
        let time = showsTimes ? self.time(mode) : .unknown
        return Button(action: action) {
            VStack(spacing: 2) {
                LucideGlyph(name: TravelModeIcons.modeIcons[mode] ?? "Shuffle", size: 18)
                if showsTimes { TravelTimeLabel(time: time) }
            }
            .foregroundStyle(isOn ? AnyShapeStyle(.tint) : AnyShapeStyle(.primary))
            .frame(maxWidth: .infinity, minHeight: showsTimes ? 48 : 36)
            .background {
                if isOn {
                    Capsule().fill(Color(.systemBackground))
                        .shadow(color: .black.opacity(0.12), radius: 3, y: 1)
                }
            }
            .contentShape(.capsule)
        }
        .buttonStyle(.plain)
        .opacity(time == .noRoute ? 0.4 : 1)
        .accessibilityLabel(Text(Self.label(mode)))
        .accessibilityAddTraits(isOn ? .isSelected : [])
    }

    static func label(_ mode: String) -> LocalizedStringKey {
        switch mode {
        case SelectedMode.walking: "directions.tripModes.walking"
        case SelectedMode.biking: "directions.tripModes.cycling"
        case SelectedMode.transit: "directions.tripModes.transit"
        case SelectedMode.driving: "directions.tripModes.driving"
        default: "directions.tripModes.all"
        }
    }
}
