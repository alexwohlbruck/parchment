import ParchmentKit
import SwiftUI

/// The feature's tags as the form edits them; nil removes a tag.
typealias TagWriter = (_ key: String, _ value: String?) -> Void

/// `TagFieldRow.vue`: one schema field as a Settings-style row, with the control its type calls for.
struct TagField: View {
    let field: FieldDefinition
    let tags: [String: String]
    let set: TagWriter

    private var widget: FieldWidget { FieldWidget(field) }
    private var key: String { FieldWidget.activeKey(field, tags: tags) }
    private var value: String { tags[key] ?? "" }

    var body: some View {
        switch widget {
        case .combo: combo
        case .multi:
            multiMenu(selected: FieldWidget.multiValues(value)) { set(key, $0.isEmpty ? nil : $0.joined(separator: ";")) }
        case .multiPrefix:
            multiMenu(selected: FieldWidget.prefixValues(field, tags: tags)) { values in
                for (key, value) in FieldWidget.prefixWrites(field, tags: tags, values: values) { set(key, value) }
            }
        case .address:
            ForEach(FieldWidget.addressKeys, id: \.self) { key in
                TagTextRow(label: t("quickEdit.\(key.replacingOccurrences(of: "addr:", with: "address."))"), placeholder: nil,
                           value: tags[key] ?? "", keyboard: key == "addr:postcode" ? .numbersAndPunctuation : .default) { set(key, $0) }
            }
        case .textarea:
            VStack(alignment: .leading, spacing: 4) {
                Text(verbatim: field.label).font(.footnote).foregroundStyle(.secondary)
                TextField(field.placeholder ?? "", text: binding, axis: .vertical).lineLimit(2...6)
            }
            .padding(.vertical, 2)
        case .hours:
            TagTextRow(label: field.label, placeholder: t("quickEdit.hours.rawPlaceholder"), value: value, keyboard: .asciiCapable) { set(key, $0) }
        default:
            TagTextRow(label: field.label, placeholder: field.placeholder, value: value, keyboard: keyboard) { set(key, $0) }
        }
    }

    private var binding: Binding<String> {
        Binding(get: { value }, set: { set(key, $0.isEmpty ? nil : $0) })
    }

    private var keyboard: UIKeyboardType {
        switch widget {
        case .number: .decimalPad
        case .tel: .phonePad
        case .url: .URL
        case .email: .emailAddress
        default: .default
        }
    }

    private var combo: some View {
        let options = field.optionList
        return Picker(selection: Binding(get: { value }, set: { set(key, $0.isEmpty ? nil : $0) })) {
            Text(verbatim: field.placeholder ?? "–").tag("")
            ForEach(options, id: \.value) { Text(verbatim: $0.label).tag($0.value) }
            if !value.isEmpty, !options.contains(where: { $0.value == value }) { Text(verbatim: value).tag(value) }
        } label: {
            Text(verbatim: field.label)
        }
        .pickerStyle(.menu)
    }

    private func multiMenu(selected: [String], write: @escaping ([String]) -> Void) -> some View {
        let options = field.optionList
        let labels = selected.map { value in options.first { $0.value == value }?.label ?? value }
        return Menu {
            ForEach(options, id: \.value) { option in
                let on = selected.contains(option.value)
                Button {
                    write(on ? selected.filter { $0 != option.value } : selected + [option.value])
                } label: {
                    if on { Label(option.label, systemImage: "checkmark") } else { Text(verbatim: option.label) }
                }
            }
        } label: {
            LabeledContent {
                HStack(spacing: 4) {
                    Text(verbatim: labels.isEmpty ? (field.placeholder ?? "–") : labels.joined(separator: ", ")).lineLimit(1)
                    Image(systemName: "chevron.up.chevron.down").font(.footnote.weight(.medium))
                }
                .foregroundStyle(.secondary)
            } label: {
                Text(verbatim: field.label).foregroundStyle(.primary)
            }
        }
        .menuActionDismissBehavior(.disabled)
        .tint(.primary)
    }
}

/// A label and its value on one row, the value edited in place on the trailing side, as Contacts edits a field.
struct TagTextRow: View {
    let label: String
    let placeholder: String?
    let value: String
    var keyboard: UIKeyboardType = .default
    let commit: (String?) -> Void

    @State private var text = ""

    var body: some View {
        LabeledContent {
            TextField(placeholder ?? "", text: $text)
                .multilineTextAlignment(.trailing)
                .keyboardType(keyboard)
                .textInputAutocapitalization(keyboard == .default ? .sentences : .never)
                .autocorrectionDisabled(keyboard != .default)
                .onChange(of: text) { _, next in if next != value { commit(next.isEmpty ? nil : next) } }
        } label: {
            Text(verbatim: label)
        }
        .onAppear { text = value }
        .onChange(of: value) { _, next in if next != text { text = next } }
    }
}

/// `FeatureChips.vue`: yes/no fields as chips that cycle unset, yes, no.
struct FeatureChips: View {
    let fields: [FieldDefinition]
    let tags: [String: String]
    let set: TagWriter

    var body: some View {
        FlowLayout(spacing: 8) {
            ForEach(fields, id: \.id) { field in
                FeatureChip(label: field.label, value: tags[field.key]) { set(field.key, FieldWidget.nextCheck(tags[field.key])) }
            }
        }
        .padding(.vertical, 6)
    }
}

/// One tri-state chip: dashed while unanswered, filled with a check for yes, muted and struck through for no.
private struct FeatureChip: View {
    let label: String
    let value: String?
    let cycle: () -> Void

    var body: some View {
        Button(action: cycle) { content }
            .buttonStyle(.plain)
            .accessibilityValue(Text(verbatim: value ?? ""))
    }

    private var content: some View {
        HStack(spacing: 4) {
            if value == "yes" { Image(systemName: "checkmark") }
            if value == "no" { Image(systemName: "xmark") }
            Text(verbatim: label).strikethrough(value == "no")
        }
        .font(.subheadline)
        .padding(.horizontal, 12)
        .frame(minHeight: 32)
        .foregroundStyle(foreground)
        .background { background }
    }

    private var foreground: AnyShapeStyle {
        switch value {
        case "yes": AnyShapeStyle(.white)
        case "no": AnyShapeStyle(.secondary)
        default: AnyShapeStyle(.primary)
        }
    }

    @ViewBuilder private var background: some View {
        switch value {
        case "yes": Capsule().fill(Theme.primary)
        case "no": Capsule().fill(.fill.secondary)
        default: Capsule().strokeBorder(.separator, style: StrokeStyle(lineWidth: 1, dash: [4, 3]))
        }
    }
}
