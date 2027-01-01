import SwiftUI

/// A menu picker whose value stays at the end of the row beside a wrapping description. A form's own `Picker` drops the
/// value onto a line of its own there, out of line with everything.
struct SettingsPicker<Value: Hashable>: View {
    @Binding var selection: Value
    let options: [(value: Value, title: Text)]
    let item: SettingsItem

    var body: some View {
        if AppPlatform.isMac {
            Picker(selection: $selection) { choices } label: { item }
        } else {
            HStack(spacing: 8) {
                item.layoutPriority(wraps ? 0 : 1)
                Spacer(minLength: 0)
                Menu {
                    Picker(selection: $selection) { choices } label: { item.title }
                        .pickerStyle(.inline)
                } label: {
                    HStack(spacing: 4) {
                        current.lineLimit(1).minimumScaleFactor(0.75)
                        Image(systemName: "chevron.up.chevron.down").imageScale(.small).fontWeight(.medium)
                    }
                }
                .layoutPriority(wraps ? 1 : 0)
                .accessibilityLabel(item.title)
                .accessibilityValue(current)
            }
        }
    }

    /// A description gives up width by wrapping; a title alone would be cut short, so there the value shrinks instead.
    private var wraps: Bool { item.description != nil }

    private var current: Text { options.first { $0.value == selection }?.title ?? Text(verbatim: "") }

    private var choices: some View {
        ForEach(options, id: \.value) { $0.title.tag($0.value) }
    }
}
