import Foundation
import GameController
import Observation

/// The command palette's session (`command-session.store`), the contextual commands views offer
/// (`useContextualCommands`), the palette's usage history, and the requests keyboard shortcuts make of views.
@Observable
final class CommandStore {
    static var shared: CommandStore { WindowRegistry.shared.active.commands }
    static let searchId = "search"

    private(set) var isPaletteOpen = false
    /// The command whose arguments are being chosen.
    private(set) var activeCommand: PaletteCommand?
    private(set) var arguments: [String] = []
    var query = ""

    /// A hardware keyboard is attached: the palette is offered on phones too.
    private(set) var hasKeyboard = GCKeyboard.coalesced != nil
    /// Bumped by ⌘F and `/`: the dashboard focuses its search field.
    private(set) var searchFocusRequest = 0
    /// Bumped by ⌥⌘S: the dashboard's sheet or card moves between peek and half.
    private(set) var cardToggleRequest = 0
    /// Bumped by Esc while the dashboard's search is open: it clears, then ends.
    private(set) var searchEscapeRequest = 0
    /// The dashboard's search is open.
    var isSearchActive = false
    /// The dashboard's sheet or card is above its peek, so ⌥⌘S reads Collapse.
    var isCardRaised = false
    var confirmingSignOut = false

    private var contextualOwners: [UUID: [PaletteCommand]] = [:]
    private var contextualOrder: [UUID] = []
    @ObservationIgnored private let defaults: UserDefaults
    @ObservationIgnored private var observers: [NSObjectProtocol] = []
    private(set) var uses: [CommandUsage.Use]

    private static let usesKey = "palette.command-uses"

    init(defaults: UserDefaults = .standard, notifications: NotificationCenter = .default) {
        self.defaults = defaults
        uses = defaults.data(forKey: Self.usesKey).flatMap { try? JSONDecoder().decode([CommandUsage.Use].self, from: $0) } ?? []
        observers = [Notification.Name.GCKeyboardDidConnect, .GCKeyboardDidDisconnect].map { name in
            notifications.addObserver(forName: name, object: nil, queue: .main) { [weak self] _ in
                MainActor.assumeIsolated { self?.hasKeyboard = GCKeyboard.coalesced != nil }
            }
        }
    }

    // MARK: Palette

    var isSearching: Bool { activeCommand?.id == Self.searchId }

    var contextualCommands: [PaletteCommand] { contextualOrder.flatMap { contextualOwners[$0] ?? [] } }

    func openPalette() {
        reset()
        isPaletteOpen = true
    }

    func closePalette() {
        isPaletteOpen = false
        reset()
    }

    /// Runs a command, or starts choosing its arguments.
    func choose(_ command: PaletteCommand) {
        guard !command.arguments.isEmpty else { return finish(command, with: []) }
        activeCommand = command
        arguments = []
        query = ""
    }

    func chooseArgument(_ value: String) {
        guard let command = activeCommand else { return }
        arguments.append(value)
        if arguments.count >= command.arguments.count {
            finish(command, with: arguments)
        } else {
            query = ""
        }
    }

    /// The argument being chosen.
    var activeArgument: CommandArgument? {
        guard let command = activeCommand, arguments.count < command.arguments.count else { return nil }
        return command.arguments[arguments.count]
    }

    /// Esc: clears the query, then leaves the argument step, then closes. False when the palette is closed.
    /// Esc on an immersive route, which keeps it for its own panels (guidance's menu).
    var immersiveEscape: (() -> Void)?

    func escape() -> Bool {
        guard isPaletteOpen else { return false }
        if !query.isEmpty {
            query = ""
        } else if activeCommand != nil {
            reset()
        } else {
            closePalette()
        }
        return true
    }

    /// Delete in an empty field leaves the argument step, as the web's `onBackspace`.
    func backOut() {
        guard query.isEmpty, activeCommand != nil else { return }
        reset()
    }

    private func finish(_ command: PaletteCommand, with arguments: [String]) {
        if command.context == nil, command.id != Self.searchId { record(command.id) }
        closePalette()
        command.run(arguments)
    }

    private func reset() {
        activeCommand = nil
        arguments = []
        query = ""
    }

    private func record(_ id: String) {
        uses = CommandUsage.record(uses, id: id, now: .now)
        defaults.set(try? JSONEncoder().encode(uses), forKey: Self.usesKey)
    }

    // MARK: Contextual commands

    func setContextual(_ commands: [PaletteCommand], owner: UUID) {
        if contextualOwners[owner] == nil { contextualOrder.append(owner) }
        contextualOwners[owner] = commands
    }

    func clearContextual(owner: UUID) {
        contextualOwners[owner] = nil
        contextualOrder.removeAll { $0 == owner }
    }

    func contextual(id: String) -> PaletteCommand? {
        contextualCommands.last { $0.id == id && $0.isAvailable() }
    }

    // MARK: Requests

    func requestSearchFocus() { searchFocusRequest &+= 1 }
    func requestCardToggle() { cardToggleRequest &+= 1 }
    func requestSearchEscape() { searchEscapeRequest &+= 1 }
}
