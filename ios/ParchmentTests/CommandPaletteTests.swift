import Foundation
import Testing
@testable import Parchment

struct FuzzyFilterTests {
    private let names = ["Go to page", "Directions", "Toggle 3D terrain", "Directions here", "Grid snapping"]

    private func filter(_ term: String) -> [String] {
        FuzzyFilter.filter(names, term: term) { [$0] }
    }

    @Test func keepsEverythingForAnEmptyTerm() {
        #expect(filter("") == names)
        #expect(filter("  ") == names)
    }

    @Test func leavesOutWhatDoesNotMatchInOrder() {
        #expect(filter("xyz").isEmpty)
        #expect(filter("rid") == ["Grid snapping"])
    }

    @Test func ranksAPrefixAboveTheSameWordLater() {
        #expect(filter("dir").prefix(2) == ["Directions", "Directions here"])
    }

    @Test func ranksAWordStartAboveAMidWordMatch() {
        #expect(filter("ter").first == "Toggle 3D terrain")
    }

    @Test func matchesScatteredLettersAfterSubstrings() {
        #expect(filter("gtp") == ["Go to page"])
    }

    @Test func ignoresCaseAndAccents() {
        #expect(FuzzyFilter.filter(["Café"], term: "CAFE") { [$0] } == ["Café"])
    }

    @Test func takesTheBestOfSeveralKeys() {
        let items = [("Units", "Metric or imperial"), ("Language", "English or Spanish")]
        #expect(FuzzyFilter.filter(items, term: "imperial") { [$0.0, $0.1] }.map(\.0) == ["Units"])
    }
}

struct CommandUsageTests {
    private let day: TimeInterval = 86_400
    private var now: Date { Date(timeIntervalSince1970: 100 * day) }

    @Test func keepsOnlyTheMostRecentUses() {
        var uses: [CommandUsage.Use] = []
        for index in 0..<(CommandUsage.limit + 5) {
            uses = CommandUsage.record(uses, id: "c\(index)", now: Date(timeIntervalSince1970: Double(index)))
        }
        #expect(uses.count == CommandUsage.limit)
        #expect(uses.first?.id == "c5")
        #expect(uses.last?.id == "c\(CommandUsage.limit + 4)")
    }

    @Test func discountsEachUseByItsAgeInDays() {
        let weights = CommandUsage.weights([
            .init(id: "a", at: now), .init(id: "a", at: now - day), .init(id: "b", at: now - 3 * day),
        ], now: now)
        #expect(abs(weights["a"]! - 1.5) < 1e-9)
        #expect(abs(weights["b"]! - 0.25) < 1e-9)
    }

    @Test func ranksByWeightAndLeavesOutUnused() {
        let commands = ["theme", "goto", "terrain", "labels"]
        let uses: [CommandUsage.Use] = [.init(id: "goto", at: now - 10 * day), .init(id: "theme", at: now)]
        #expect(CommandUsage.suggest(commands, id: { $0 }, uses: uses, now: now) == ["theme", "goto"])
    }

    @Test func letsFrequentUseOutweighOneRecentUse() {
        let uses = Array(repeating: CommandUsage.Use(id: "labels", at: now - 2 * day), count: 4) + [.init(id: "terrain", at: now)]
        #expect(CommandUsage.suggest(["terrain", "labels"], id: { $0 }, uses: uses, now: now).first == "labels")
    }

    @Test func stopsAtTheLimitAndIgnoresCommandsNotOffered() {
        let all = ["a", "b", "c"]
        #expect(CommandUsage.suggest(all, id: { $0 }, uses: all.map { .init(id: $0, at: now) }, now: now, limit: 2).count == 2)
        #expect(CommandUsage.suggest(all, id: { $0 }, uses: [.init(id: "gone", at: now)], now: now).isEmpty)
    }
}

@MainActor
struct CommandGroupsTests {
    private func command(_ id: String, _ name: String, category: CommandCategory = .general, context: String? = nil,
                         available: Bool = true) -> PaletteCommand {
        PaletteCommand(id: id, name: name, systemImage: "circle", context: context, category: category,
                       isAvailable: { available }, run: { _ in })
    }

    private var global: [PaletteCommand] {
        [command("engine", "Map projection", category: .map), command("search", "Search"),
         command("theme", "Accent colour", category: .appearance), command("terrain", "3D terrain", category: .map)]
    }

    private func shape(_ groups: [CommandGroups.Group]) -> [String] {
        groups.map { "\($0.id):\($0.items.map(\.id).joined(separator: ","))" }
    }

    @Test func ordersCategoriesAsTheWebAndDefaultsToGeneral() {
        let groups = CommandGroups.groups(global: global, contextual: [], query: "", uses: [], now: .now)
        #expect(shape(groups) == ["general:search", "appearance:theme", "map:engine,terrain"])
    }

    @Test func ordersCategoriesByTheirBestMatchWhileTyping() {
        let groups = CommandGroups.groups(global: global, contextual: [], query: "ter", uses: [], now: .now)
        #expect(shape(groups).first == "map:terrain")
    }

    @Test func putsContextFirstThenFrequent() {
        let contextual = [command("place.directions", "Directions here", context: "Blue Bottle")]
        let groups = CommandGroups.groups(global: global, contextual: contextual, query: "",
                                          uses: [.init(id: "terrain", at: .now)], now: .now)
        #expect(shape(groups) == ["context:Blue Bottle:place.directions", "suggested:terrain", "general:search",
                                  "appearance:theme", "map:engine"])
    }

    @Test func hidesCommandsThatAreUnavailable() {
        let groups = CommandGroups.groups(global: [command("ask", "Ask", available: false)], contextual: [], query: "",
                                          uses: [], now: .now)
        #expect(groups.isEmpty)
    }
}

struct HotkeyTests {
    @Test func everyComboIsUnique() {
        let combos = Hotkey.allCases.map(\.combo)
        #expect(Set(combos).count == combos.count)
    }

    @Test func goesToPagesWithCommandAndADigitInOrder() {
        #expect(Hotkey.gotoPages.map(\.combo.key) == ["1", "2", "3", "4", "5", "6"])
        #expect(Hotkey.gotoPages.allSatisfy { $0.combo.modifiers == .command })
    }

    @Test func everyShortcutIsInAMenu() {
        let listed = Hotkey.items(in: .navigation) + Hotkey.items(in: .map) + Hotkey.items(in: .view)
        #expect(Set(listed) == Set(Hotkey.allCases))
        #expect(Hotkey.items(in: .map) == [.zoomIn, .zoomOut, .locate, .resetNorth, .layers])
    }

    /// All but the card toggle, which the Mac leaves to the system's Show Sidebar.
    @Test func everyShortcutIsInAMacMenu() {
        let listed = Hotkey.items(inMac: .app) + Hotkey.items(inMac: .edit) + Hotkey.items(inMac: .view) + Hotkey.items(inMac: .go)
        let expected = Hotkey.allCases.filter { $0 != .toggleCard }
        #expect(listed.count == expected.count)
        #expect(Set(listed) == Set(expected))
        #expect(Hotkey.items(inMac: .app) == [.settings])
        #expect(Hotkey.items(inMac: .edit) == [.search])
        #expect(Hotkey.items(inMac: .view) == [.zoomIn, .zoomOut, .resetNorth, .layers])
    }

    @Test func onlyEscapeWorksInImmersiveRoutes() {
        #expect(Hotkey.allCases.filter { $0.isAllowed(immersive: true) } == [.close])
        #expect(Hotkey.allCases.allSatisfy { $0.isAllowed(immersive: false) })
    }

    @Test func drawsGlyphsInApplesOrder() {
        #expect(Hotkey.toggleCard.combo.glyphs == "⌥⌘S")
        #expect(Hotkey.layers.combo.glyphs == "⇧⌘L")
        #expect(Hotkey.palette.combo.glyphs == "⌘K")
        #expect(Hotkey.close.combo.glyphs == "⎋")
    }
}
