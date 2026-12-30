import Foundation

/// `TagFieldRow.vue`'s choice of control for a field, and how each reads and writes its tags.
nonisolated enum FieldWidget: Equatable, Sendable {
    case text, number, tel, url, email, textarea, hours, address
    case combo
    /// `semiCombo`: one key holding `a;b`.
    case multi
    /// `multiCombo`: `<key><option>=yes` per chosen option.
    case multiPrefix

    init(_ field: FieldDefinition) {
        if field.key == "opening_hours" { self = .hours; return }
        let hasOptions = !(field.options ?? [:]).isEmpty
        switch field.type {
        case "address": self = .address
        case "combo", "typeCombo", "networkCombo", "access", "radio": self = hasOptions ? .combo : .text
        case "semiCombo", "manyCombo": self = .multi
        case "multiCombo": self = .multiPrefix
        case "number", "roadspeed", "roadheight": self = .number
        case "tel": self = .tel
        case "url": self = .url
        case "email": self = .email
        case "textarea": self = .textarea
        default: self = .text
        }
    }

    /// The key holding the field's value now: the first of its alternative keys present, else its own.
    static func activeKey(_ field: FieldDefinition, tags: [String: String]) -> String {
        field.keys?.first { tags[$0] != nil } ?? field.key
    }

    static func multiValues(_ value: String?) -> [String] {
        (value ?? "").split(separator: ";").map { $0.trimmingCharacters(in: .whitespaces) }.filter { !$0.isEmpty }
    }

    static func prefixValues(_ field: FieldDefinition, tags: [String: String]) -> [String] {
        tags.filter { $0.key.hasPrefix(field.key) && $0.value == "yes" }.map { String($0.key.dropFirst(field.key.count)) }.sorted()
    }

    /// The writes that make a multiCombo hold exactly `values`; nil removes a tag.
    static func prefixWrites(_ field: FieldDefinition, tags: [String: String], values: [String]) -> [(String, String?)] {
        let current = prefixValues(field, tags: tags)
        return current.filter { !values.contains($0) }.map { (field.key + $0, nil) } + values.map { (field.key + $0, "yes") }
    }

    /// The tri-state chip's next value: unset → yes → no → unset.
    static func nextCheck(_ value: String?) -> String? {
        switch value ?? "" {
        case "": "yes"
        case "yes": "no"
        default: nil
        }
    }

    static let addressKeys = ["addr:housenumber", "addr:street", "addr:unit", "addr:city", "addr:postcode"]
}
