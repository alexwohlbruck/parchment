import Foundation

/// A hosted model Ask can run on (`LanguageModelOption`). Prices are USD per million tokens.
nonisolated struct LanguageModelOption: Decodable, Hashable, Sendable {
    var id: String
    var name: String
    var provider: String?
    var inputPrice: Double
    var outputPrice: Double
}

/// `SearchPicker.vue` over OpenRouter's models: the recommended ones first, then the rest by lab, and any typed id.
nonisolated enum ModelPicker {
    struct Option: Hashable, Sendable {
        var id: String
        var name: String
        var provider: String?
        var inputPrice: Double?
    }

    enum Heading: Hashable, Sendable {
        case recommended
        case lab(String)
        case other
    }

    struct Group: Hashable, Sendable {
        var heading: Heading
        var options: [Option]
    }

    static let recommended: [Option] = [
        Option(id: "meta/muse-ember-1.1", name: "Muse Ember 1.1"),
        Option(id: "anthropic/claude-haiku-5.5", name: "Claude Haiku 5.5"),
        Option(id: "openai/gpt-6.2-sol", name: "GPT-6.2 Sol"),
        Option(id: "anthropic/claude-sonnet-5.5", name: "Claude Sonnet 5.5"),
    ]

    static func option(_ model: LanguageModelOption) -> Option {
        Option(id: model.id, name: model.name, provider: model.provider, inputPrice: model.inputPrice)
    }

    /// The selected model as the field shows it: its name when known, else the id.
    static func current(_ selected: String?, models: [LanguageModelOption]) -> Option? {
        guard let selected, !selected.isEmpty else { return nil }
        return pinned(models: models).first { $0.id == selected }
            ?? models.first { $0.id == selected }.map(option)
            ?? Option(id: selected, name: selected)
    }

    static func groups(models: [LanguageModelOption], selected: String?, query: String) -> [Group] {
        let pinnedIds = Set(recommended.map(\.id))
        var pinned = pinned(models: models)
        if let current = current(selected, models: models), !pinnedIds.contains(current.id) { pinned.append(current) }

        var labs: [String: [Option]] = [:]
        for model in models where !pinnedIds.contains(model.id) && model.id != selected {
            let option = option(model)
            guard matches(option, query) else { continue }
            labs[model.provider ?? "", default: []].append(option)
        }
        let rest = labs.keys.sorted { a, b in
            a.isEmpty != b.isEmpty ? b.isEmpty : a.localizedCaseInsensitiveCompare(b) == .orderedAscending
        }.map { Group(heading: $0.isEmpty ? .other : .lab($0), options: labs[$0] ?? []) }

        let shown = pinned.filter { matches($0, query) }
        return (shown.isEmpty ? [] : [Group(heading: .recommended, options: shown)]) + rest
    }

    /// A typed id that isn't listed, offered as "Use …".
    static func custom(_ query: String, selected: String?, models: [LanguageModelOption]) -> String? {
        let id = query.trimmingCharacters(in: .whitespaces)
        guard id.contains("/"), !id.contains(" "), id != selected, !models.contains(where: { $0.id == id }) else { return nil }
        return id
    }

    private static func pinned(models: [LanguageModelOption]) -> [Option] {
        recommended.map { pin in
            guard let loaded = models.first(where: { $0.id == pin.id }) else { return pin }
            return Option(id: pin.id, name: pin.name, provider: loaded.provider, inputPrice: loaded.inputPrice)
        }
    }

    private static func matches(_ option: Option, _ query: String) -> Bool {
        let q = query.trimmingCharacters(in: .whitespaces)
        return q.isEmpty || [option.name, option.id, option.provider ?? ""].contains { $0.localizedCaseInsensitiveContains(q) }
    }
}
