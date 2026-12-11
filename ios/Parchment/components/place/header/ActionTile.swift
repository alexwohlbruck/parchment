import SwiftUI

/// A symbol over its label on a 52-point glass tile, filling an equal share of the row. The label never shrinks, so
/// a row that can't fit it at full size is rejected by `ViewThatFits`.
struct ActionLabel: View {
    let title: LocalizedStringKey
    let systemImage: String
    var prominent = false

    var body: some View {
        ActionTile(prominent: prominent) {
            Image(systemName: systemImage).font(.body.weight(.semibold))
        } label: {
            Text(title)
        }
    }
}

/// The tile itself: any icon over any label, in the action row's metrics.
struct ActionTile<Icon: View, Label: View>: View {
    var prominent = false
    @ViewBuilder let icon: Icon
    @ViewBuilder let label: Label

    @Environment(\.isEnabled) private var isEnabled

    var body: some View {
        VStack(spacing: 4) {
            icon.frame(height: 22)
                .foregroundStyle(prominent ? Theme.primaryForeground : Theme.primary)
            label.font(.caption.weight(.medium)).lineLimit(1).fixedSize()
                .foregroundStyle(prominent ? Theme.primaryForeground : .primary)
        }
        .padding(.horizontal, 4)
        .frame(maxWidth: .infinity, minHeight: 52, maxHeight: 52)
        .glassEffect(prominent ? .regular.tint(Theme.primary).interactive() : .regular.interactive(),
                     in: .rect(cornerRadius: 12, style: .continuous))
        .opacity(isEnabled ? 1 : 0.5)
        .contentShape(.rect(cornerRadius: 12, style: .continuous))
        // A 52-point tile can't grow with the text, so larger sizes read through the large content viewer.
        .dynamicTypeSize(...DynamicTypeSize.xLarge)
        .accessibilityShowsLargeContentViewer()
    }
}
