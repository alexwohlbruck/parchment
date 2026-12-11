import SwiftUI

/// One value (`MeasureReadout.vue`): large with its label above, as the Measure app shows its total, or a row. A tap
/// steps its unit.
struct MeasureReadout: View {
    let label: LocalizedStringKey
    let value: String?
    var prominent = false
    let cycle: () -> Void

    var body: some View {
        Button(action: cycle) {
            if prominent {
                VStack(alignment: .leading, spacing: 2) {
                    Text(label).font(.caption).foregroundStyle(.secondary)
                    Text(verbatim: value ?? "—").font(.largeTitle.weight(.semibold).monospacedDigit())
                        .foregroundStyle(.primary)
                        .contentTransition(.numericText())
                }
                .frame(maxWidth: .infinity, alignment: .leading)
            } else {
                HStack {
                    Text(label).foregroundStyle(.secondary)
                    Spacer()
                    Text(verbatim: value ?? "—").fontWeight(.medium).monospacedDigit().foregroundStyle(.primary)
                }
                .font(.subheadline)
                .frame(minHeight: 44)
            }
        }
        .buttonStyle(.plain)
        .contentShape(.rect)
        .accessibilityElement(children: .ignore)
        .accessibilityLabel(Text(label))
        .accessibilityValue(Text(verbatim: value ?? "—"))
        .accessibilityHint(Text("measure.cycleUnit"))
        .accessibilityAdjustableAction { _ in cycle() }
    }
}
