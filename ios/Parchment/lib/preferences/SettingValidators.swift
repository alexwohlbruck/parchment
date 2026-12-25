import ParchmentKit
/// The web's `setting-validators.ts`: which stored values this app knows and can use.
nonisolated enum SettingValidators {
    typealias Validator = @Sendable (JSONValue) -> Bool

    static func oneOf(_ values: [String]) -> Validator {
        { value in value.stringValue.map(values.contains) ?? false }
    }

    static let isBoolean: Validator = { if case .bool = $0 { true } else { false } }

    static let isStringArray: Validator = { value in
        guard case .array(let items) = value else { return false }
        return items.allSatisfy { $0.stringValue != nil }
    }

    /// The fields of `stored` that pass their validator; anything else is left out.
    static func pickValid(_ validators: [String: Validator], _ stored: JSONValue?) -> [String: JSONValue] {
        guard let object = stored?.objectValue else { return [:] }
        return object.filter { key, value in validators[key]?(value) ?? false }
    }
}
