import SwiftUI

/// A settings row: coloured icon tile, title, and the current value trailing.
struct SettingsItem<Value: View>: View {
    let title: LocalizedStringKey
    let systemImage: String
    let color: ThemeColor
    @ViewBuilder let value: Value

    var body: some View {
        LabeledContent {
            value
        } label: {
            Label {
                Text(title)
            } icon: {
                ItemIcon(systemImage: systemImage, color: color, variant: .solid, size: 30)
            }
        }
    }
}
