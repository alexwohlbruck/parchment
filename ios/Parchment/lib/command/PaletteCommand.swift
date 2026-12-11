import Foundation

/// The web's `COMMAND_CATEGORIES`, in its order.
nonisolated enum CommandCategory: String, CaseIterable, Sendable {
    case general, appearance, map, tools

    var headingKey: String { "palette.categories.\(rawValue)" }
}

/// One row the palette can run: the web's `Command`.
struct PaletteCommand: Identifiable {
    let id: String
    let name: String
    var description: String?
    var keywords: String?
    var systemImage: String
    /// The page or item a contextual command belongs to, such as a place's name.
    var context: String?
    var category: CommandCategory = .general
    var shortcut: Hotkey?
    var arguments: [CommandArgument] = []
    var isAvailable: () -> Bool = { true }
    /// Called with one value per argument, once every argument is chosen.
    let run: ([String]) -> Void
}

/// One step a command asks for before it runs: the web's `CommandArgument`.
struct CommandArgument {
    enum Kind { case list, color }

    let id: String
    let name: String
    var kind: Kind = .list
    let options: () -> [ArgumentOption]
    /// The value in effect, checked in the list.
    var selected: () -> String? = { nil }
}

struct ArgumentOption: Identifiable, Equatable {
    let value: String
    let name: String
    var description: String?
    var systemImage: String?

    var id: String { value }
}

/// The palette's top level, grouped as `CommandPalette.vue` groups it.
enum CommandGroups {
    struct Group: Identifiable {
        enum Heading: Equatable {
            case context(String)
            case suggested
            case category(CommandCategory)
        }

        let heading: Heading
        let items: [PaletteCommand]

        var id: String {
            switch heading {
            case .context(let name): "context:\(name)"
            case .suggested: "suggested"
            case .category(let category): category.rawValue
            }
        }
    }

    /// Contextual commands under their context, then Frequent, then each category. While typing, Frequent takes only
    /// from the five closest matches and the categories follow their best match.
    static func groups(global: [PaletteCommand], contextual: [PaletteCommand], query: String,
                       uses: [CommandUsage.Use], now: Date) -> [Group] {
        let filtered = filter(global, query: query)
        let suggested = CommandUsage.suggest(query.isEmpty ? filtered : Array(filtered.prefix(CommandUsage.suggestedLimit)),
                                             id: \.id, uses: uses, now: now)
        let suggestedIds = Set(suggested.map(\.id))
        let rest = filtered.filter { !suggestedIds.contains($0.id) }
        return byContext(filter(contextual, query: query))
            + (suggested.isEmpty ? [] : [Group(heading: .suggested, items: suggested)])
            + byCategory(rest, byRelevance: !query.isEmpty)
    }

    static func filter(_ commands: [PaletteCommand], query: String) -> [PaletteCommand] {
        FuzzyFilter.filter(commands.filter { $0.isAvailable() }, term: query) { [$0.name, $0.description, $0.keywords] }
    }

    static func byContext(_ commands: [PaletteCommand]) -> [Group] {
        var order: [String] = []
        var items: [String: [PaletteCommand]] = [:]
        for command in commands {
            guard let context = command.context else { continue }
            if items[context] == nil { order.append(context) }
            items[context, default: []].append(command)
        }
        return order.map { Group(heading: .context($0), items: items[$0]!) }
    }

    static func byCategory(_ commands: [PaletteCommand], byRelevance: Bool) -> [Group] {
        let order: [CommandCategory] = byRelevance
            ? commands.map(\.category).reduce(into: []) { if !$0.contains($1) { $0.append($1) } }
            : CommandCategory.allCases
        return order.compactMap { category in
            let items = commands.filter { $0.category == category }
            return items.isEmpty ? nil : Group(heading: .category(category), items: items)
        }
    }
}
