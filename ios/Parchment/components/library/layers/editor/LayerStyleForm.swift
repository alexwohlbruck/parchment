import ParchmentKit
import SwiftUI
import UIKit

/// `StyleForm.vue` and `PropertyField.vue`: every catalogued property for the layer type, in sections. Setting a
/// property writes it; Reset removes the key rather than writing the default.
struct LayerStyleForm: View {
    @Binding var draft: LayerDraft

    @State private var expanded: Set<String> = []
    @State private var editingJson: StyleCatalogue.Property?

    var body: some View {
        let catalogue = StyleCatalogue.shared
        ForEach(Array(catalogue.sections(draft.kind).enumerated()), id: \.element) { index, section in
            let properties = catalogue.properties(draft.kind, section: section)
            Section {
                DisclosureGroup(isExpanded: Binding(
                    get: { expanded.contains(section) != (index == 0) },
                    set: { open in if open != (index == 0) { expanded.insert(section) } else { expanded.remove(section) } }
                )) {
                    ForEach(properties) { property in
                        LayerPropertyRow(property: property, value: value(property), set: { write(property, $0) },
                                         editJson: { editingJson = property })
                    }
                } label: {
                    HStack {
                        Text(LocalizedStringKey("layers.editor.sections.\(section)")).font(.headline)
                        let set = properties.filter { value($0) != nil }.count
                        if set > 0 {
                            Text(set, format: .number).font(.caption.monospacedDigit()).foregroundStyle(.secondary)
                                .padding(.horizontal, 6).padding(.vertical, 1).background(.fill.tertiary, in: .capsule)
                        }
                    }
                }
            }
        }
        .sheet(item: $editingJson) { property in
            NavigationStack {
                Form {
                    Section {
                        JsonField(value: value(property)) { write(property, $0) }
                    } footer: {
                        Text(verbatim: property.key).font(.footnote.monospaced())
                    }
                }
                .navigationTitle(Text(verbatim: property.label))
                .navigationBarTitleDisplayMode(.inline)
                .toolbar { ToolbarItem(placement: .confirmationAction) { Button(role: .close) { editingJson = nil } } }
            }
            .presentationDetents([.medium, .large])
        }
    }

    private func value(_ property: StyleCatalogue.Property) -> JSONValue? {
        property.bag == "paint" ? draft.paint[property.key] : draft.layout[property.key]
    }

    private func write(_ property: StyleCatalogue.Property, _ value: JSONValue?) {
        let cleared = value == nil || value == .string("")
        if property.bag == "paint" {
            draft.paint[property.key] = cleared ? nil : value
        } else {
            draft.layout[property.key] = cleared ? nil : value
        }
    }
}

/// One style property with the control its type deserves; an expression hands over to JSON.
private struct LayerPropertyRow: View {
    let property: StyleCatalogue.Property
    let value: JSONValue?
    let set: (JSONValue?) -> Void
    let editJson: () -> Void

    private var current: JSONValue? { value ?? property.defaultValue }

    var body: some View {
        if property.control == "range", !StyleCatalogue.isExpression(value) {
            VStack(alignment: .leading, spacing: 2) {
                HStack {
                    label
                    Spacer()
                    Text((current?.numberValue ?? property.min ?? 0).formatted(.number.precision(.fractionLength(0...2))))
                        .font(.subheadline.monospacedDigit()).foregroundStyle(.secondary)
                    reset
                }
                Slider(value: Binding(get: { current?.numberValue ?? property.min ?? 0 }, set: { set(.number($0)) }),
                       in: (property.min ?? 0)...(property.max ?? 1), step: property.step ?? 0.05)
            }
        } else {
            HStack(spacing: 8) {
                label
                Spacer(minLength: 8)
                if StyleCatalogue.isExpression(value) {
                    Button("layers.editor.expression", systemImage: "curlybraces", action: editJson)
                        .buttonStyle(.bordered).controlSize(.small)
                } else {
                    control
                }
                reset
            }
        }
    }

    private var label: some View {
        Text(verbatim: property.label)
            .font(.subheadline)
            .lineLimit(1)
            .help(Text(verbatim: property.hint ?? property.key))
            .accessibilityHint(Text(verbatim: property.hint ?? ""))
    }

    @ViewBuilder
    private var reset: some View {
        if value != nil {
            Button { set(nil) } label: { Image(systemName: "arrow.counterclockwise") }
                .buttonStyle(.borderless)
                .foregroundStyle(.secondary)
                .accessibilityLabel(Text("layers.editor.resetProperty"))
        }
    }

    @ViewBuilder
    private var control: some View {
        switch property.control {
        case "color":
            ColorPicker(selection: Binding(
                get: { Color(uiColor: UIColor(css: CSSColor(current?.stringValue ?? "#000000") ?? CSSColor("#000000")!)) },
                set: { set(.string(Self.hex($0))) }
            ), supportsOpacity: false) { EmptyView() }
            .labelsHidden()
        case "boolean":
            Toggle(isOn: Binding(get: { current?.boolValue ?? false }, set: { set(.bool($0)) })) { EmptyView() }
                .labelsHidden()
        case "select":
            Picker(selection: Binding(get: { current?.stringValue ?? "" }, set: { set(.string($0)) })) {
                ForEach(property.options, id: \.self) { Text(verbatim: $0).tag($0) }
            } label: {
                EmptyView()
            }
            .labelsHidden()
        case "number":
            field(value?.numberValue.map { $0.formatted(.number.grouping(.never)) } ?? "", placeholder: placeholder, keyboard: .numbersAndPunctuation) {
                set(Double($0).map(JSONValue.number))
            }
        case "point":
            field(list(value), placeholder: placeholder, keyboard: .numbersAndPunctuation) { text in
                let numbers = text.split(separator: ",").compactMap { Double($0.trimmingCharacters(in: .whitespaces)) }
                set(numbers.count == 2 ? .array(numbers.map(JSONValue.number)) : nil)
            }
        case "numbers":
            field(list(value), placeholder: placeholder, keyboard: .numbersAndPunctuation) { text in
                let numbers = text.split(separator: ",").compactMap { Double($0.trimmingCharacters(in: .whitespaces)) }
                set(numbers.isEmpty ? nil : .array(numbers.map(JSONValue.number)))
            }
        case "strings":
            field(list(value), placeholder: placeholder, keyboard: .default) { text in
                let parts = text.split(separator: ",").map { $0.trimmingCharacters(in: .whitespaces) }.filter { !$0.isEmpty }
                set(parts.isEmpty ? nil : .array(parts.map(JSONValue.string)))
            }
        default:
            field(value?.stringValue ?? "", placeholder: placeholder, keyboard: .default) { set($0.isEmpty ? nil : .string($0)) }
        }
    }

    /// The spec default shown where nothing is set, rather than written into the layer.
    private var placeholder: String {
        switch property.defaultValue {
        case .array(let items)?: items.map { $0.numberValue.map { $0.formatted(.number.grouping(.never)) } ?? $0.stringValue ?? "" }.joined(separator: ", ")
        case .number(let n)?: n.formatted(.number.grouping(.never))
        case .string(let s)?: s
        case .bool(let b)?: b ? "true" : "false"
        default: ""
        }
    }

    private func list(_ value: JSONValue?) -> String {
        (value?.arrayValue ?? []).map { $0.numberValue.map { $0.formatted(.number.grouping(.never)) } ?? $0.stringValue ?? "" }.joined(separator: ", ")
    }

    private func field(_ text: String, placeholder: String, keyboard: UIKeyboardType, commit: @escaping (String) -> Void) -> some View {
        PropertyTextField(initial: text, placeholder: placeholder, keyboard: keyboard, commit: commit)
            .frame(maxWidth: 160)
    }

    static func hex(_ color: Color) -> String {
        var r: CGFloat = 0, g: CGFloat = 0, b: CGFloat = 0, a: CGFloat = 0
        UIColor(color).getRed(&r, green: &g, blue: &b, alpha: &a)
        func byte(_ v: CGFloat) -> Int { Int((min(1, max(0, v)) * 255).rounded()) }
        return String(format: "#%02x%02x%02x", byte(r), byte(g), byte(b))
    }
}

/// A text field that writes on submit or when focus leaves, so a half-typed number isn't applied.
private struct PropertyTextField: View {
    let initial: String
    let placeholder: String
    let keyboard: UIKeyboardType
    let commit: (String) -> Void

    @State private var text = ""
    @FocusState private var focused: Bool

    var body: some View {
        TextField(placeholder, text: $text)
            .multilineTextAlignment(.trailing)
            .keyboardType(keyboard)
            .autocorrectionDisabled()
            .textInputAutocapitalization(.never)
            .focused($focused)
            .onSubmit { commit(text.trimmingCharacters(in: .whitespaces)) }
            .onChange(of: focused) { _, now in if !now { commit(text.trimmingCharacters(in: .whitespaces)) } }
            .onChange(of: initial, initial: true) { _, next in if !focused { text = next } }
    }
}
