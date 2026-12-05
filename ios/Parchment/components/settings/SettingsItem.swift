import SwiftUI

/// A settings row: coloured icon tile, title with an optional subtitle, and the current value trailing.
struct SettingsItem<Value: View>: View {
    let title: LocalizedStringKey
    var subtitle: String?
    let systemImage: String
    let color: ThemeColor
    @ViewBuilder let value: Value

    var body: some View {
        LabeledContent {
            value
        } label: {
            Label {
                Text(title)
                if let subtitle {
                    Text(verbatim: subtitle)
                        .lineLimit(1)
                }
            } icon: {
                ItemIcon(systemImage: systemImage, color: color, variant: .solid, size: 30)
            }
        }
    }
}
