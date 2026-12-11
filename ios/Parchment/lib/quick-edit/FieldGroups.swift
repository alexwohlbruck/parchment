import Foundation

/// `field-groups.ts`: a preset's fields sorted into sections, yes/no fields gathered as chips, dependent fields hidden
/// until the field they depend on says they apply.
nonisolated enum FieldGroups {
    enum SectionId: String, CaseIterable, Sendable {
        case basics, features, hours, address, contact, more

        var titleKey: String { "quickEdit.section.\(rawValue)" }
    }

    struct Section: Hashable, Sendable {
        var id: SectionId
        var fields: [FieldDefinition]
        var filled: Int
    }

    private static let checkTypes: Set<String> = ["check", "defaultCheck", "onewayCheck"]
    private static let contactKeys: Set<String> = [
        "phone", "mobile", "fax", "email", "website", "url", "contact:phone", "contact:website", "contact:email",
    ]
    private static let explicitDependencies = [
        "opening_hours/drive_through": "drive_through",
        "toilets/disposal": "toilets",
        "toilets/wheelchair": "toilets",
        "toilets/menstrual_products": "toilets",
        "changing_table/location": "changing_table",
        "smoking/outside": "smoking",
        "internet_access/ssid": "internet_access",
        "internet_access/fee": "internet_access",
        "self_service/laundry": "self_service",
    ]
    private static let absentValues: Set<String> = ["no", "none", "false"]

    static func isCheck(_ field: FieldDefinition) -> Bool { checkTypes.contains(field.type) }

    static func section(for field: FieldDefinition) -> SectionId {
        if isCheck(field) { return .features }
        if field.type == "address" { return .address }
        if field.key.hasPrefix("addr:") || field.key == "building" || field.key == "level" { return .address }
        if field.key.contains("opening_hours") || field.key.hasSuffix("_hours") { return .hours }
        if contactKeys.contains(field.key) || field.key.hasPrefix("contact:") { return .contact }
        return field.primary == true ? .basics : .more
    }

    private static func dependencyId(of field: FieldDefinition) -> String? {
        if let explicit = explicitDependencies[field.id] { return explicit }
        guard let slash = field.id.lastIndex(of: "/"), slash > field.id.startIndex else { return nil }
        return String(field.id[..<slash])
    }

    static func isVisible(_ field: FieldDefinition, in fields: [FieldDefinition], tags: [String: String]) -> Bool {
        guard let dependencyId = dependencyId(of: field) else { return true }
        if tags[field.key]?.isEmpty == false { return true }
        let key = fields.first { $0.id == dependencyId }?.key ?? dependencyId
        guard let value = tags[key], !value.isEmpty else { return false }
        return !absentValues.contains(value)
    }

    static func group(_ fields: [FieldDefinition], tags: [String: String]) -> [Section] {
        var seen = Set<String>()
        var buckets: [SectionId: [FieldDefinition]] = [:]
        for field in fields where seen.insert(field.id).inserted && isVisible(field, in: fields, tags: tags) {
            buckets[section(for: field), default: []].append(field)
        }
        return SectionId.allCases.compactMap { id in
            guard let fields = buckets[id], !fields.isEmpty else { return nil }
            return Section(id: id, fields: fields, filled: fields.filter { hasValue($0, tags: tags) }.count)
        }
    }

    static func hasValue(_ field: FieldDefinition, tags: [String: String]) -> Bool {
        if field.type == "address" { return tags.keys.contains { $0.hasPrefix("addr:") } }
        if tags[field.key]?.isEmpty == false { return true }
        return tags.keys.contains { $0.hasPrefix("\(field.key):") }
    }

    /// One line saying what a collapsed section holds.
    static func preview(_ section: Section, tags: [String: String]) -> String {
        switch section.id {
        case .features:
            return section.fields.filter { tags[$0.key] == "yes" }.map(\.label).joined(separator: ", ")
        case .hours:
            return tags["opening_hours"] ?? ""
        case .address:
            let street = [tags["addr:housenumber"], tags["addr:street"]].compactMap { $0 }.filter { !$0.isEmpty }.joined(separator: " ")
            return [street, tags["addr:city"] ?? ""].filter { !$0.isEmpty }.joined(separator: ", ")
        case .contact:
            return tags["phone"] ?? tags["website"] ?? tags["email"] ?? ""
        case .basics, .more:
            return section.fields.filter { hasValue($0, tags: tags) }.map(\.label).joined(separator: ", ")
        }
    }
}
