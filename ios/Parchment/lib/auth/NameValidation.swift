/// The web's `nameValid` and `nameDirty` for the profile's name editor.
nonisolated enum NameValidation {
    static let maxLength = 64

    static func canSave(first: String, last: String, savedFirst: String?, savedLast: String?) -> Bool {
        let dirty = first != (savedFirst ?? "") || last != (savedLast ?? "")
        let trimmed = [first, last].map { $0.trimmingCharacters(in: .whitespacesAndNewlines) }
        let valid = trimmed.contains { !$0.isEmpty } && trimmed.allSatisfy { $0.count <= maxLength }
        return dirty && valid
    }
}
