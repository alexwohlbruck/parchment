import Foundation

/// 24c's shortcut table: the web's hotkeys moved to ⌘ combinations, as the HIG expects. The menus, the ⌘ overlay,
/// the palette's hints and the handlers all read it.
nonisolated enum Hotkey: String, CaseIterable, Sendable {
    case palette, search, settings, directions
    case gotoDashboard, gotoDirections, gotoLibrary, gotoLookout, gotoTimeline, gotoOfflineMaps
    case back, close
    case zoomIn, zoomOut, locate, resetNorth, layers
    case toggleCard

    nonisolated enum Menu: Sendable {
        /// `navigation.title`
        case navigation
        /// `map.title`
        case map
        /// After the system's sidebar group in View.
        case view
    }

    nonisolated struct Modifiers: OptionSet, Hashable, Sendable {
        let rawValue: Int
        static let command = Modifiers(rawValue: 1)
        static let shift = Modifiers(rawValue: 2)
        static let option = Modifiers(rawValue: 4)
    }

    /// A key and its modifiers. `key` is the character, or `escape`.
    nonisolated struct Combo: Hashable, Sendable {
        let key: String
        var modifiers: Modifiers = .command

        static let escape = "escape"

        /// As the system draws it, modifiers in Apple's order: ⌥⇧⌘.
        var glyphs: String {
            (modifiers.contains(.option) ? "⌥" : "") + (modifiers.contains(.shift) ? "⇧" : "")
                + (modifiers.contains(.command) ? "⌘" : "") + (key == Self.escape ? "⎋" : key.uppercased())
        }
    }

    var combo: Combo {
        switch self {
        case .palette: Combo(key: "k")
        case .search: Combo(key: "f")
        case .settings: Combo(key: ",")
        case .directions: Combo(key: "d")
        case .gotoDashboard: Combo(key: "1")
        case .gotoDirections: Combo(key: "2")
        case .gotoLibrary: Combo(key: "3")
        case .gotoLookout: Combo(key: "4")
        case .gotoTimeline: Combo(key: "5")
        case .gotoOfflineMaps: Combo(key: "6")
        case .back: Combo(key: "[")
        case .close: Combo(key: Combo.escape, modifiers: [])
        case .zoomIn: Combo(key: "+")
        case .zoomOut: Combo(key: "-")
        case .locate: Combo(key: "l")
        case .resetNorth: Combo(key: "n", modifiers: [.command, .shift])
        case .layers: Combo(key: "l", modifiers: [.command, .shift])
        case .toggleCard: Combo(key: "s", modifiers: [.command, .option])
        }
    }

    /// The existing web key that names the action.
    var labelKey: String {
        switch self {
        case .palette: "palette.commands.openPalette.name"
        case .search: "palette.commands.search.name"
        case .settings: "settings.title"
        case .directions: "directions.title"
        case .gotoDashboard: "palette.commands.goto.pages.dashboard"
        case .gotoDirections: "palette.commands.goto.pages.directions"
        case .gotoLibrary: "library.title"
        case .gotoLookout: "palette.commands.goto.pages.lookout"
        case .gotoTimeline: "timeline.title"
        case .gotoOfflineMaps: "offlineMaps.title"
        case .back: "general.back"
        case .close: "general.close"
        case .zoomIn: "map.controls.zoomIn"
        case .zoomOut: "map.controls.zoomOut"
        case .locate: "map.controls.locate"
        case .resetNorth: "map.controls.resetNorth"
        case .layers: "layers.title"
        case .toggleCard: "general.expand"
        }
    }

    var menu: Menu {
        switch self {
        case .zoomIn, .zoomOut, .locate, .resetNorth, .layers: .map
        case .toggleCard: .view
        default: .navigation
        }
    }

    /// The Mac's menu bar (24g): Settings in the app menu, search as Edit → Find, the map and the card in View, and
    /// pages, Directions and location in Go, as Maps on Mac.
    nonisolated enum MacMenu: Sendable {
        case app, edit, view, go
    }

    var macMenu: MacMenu {
        switch self {
        case .settings: .app
        case .search: .edit
        case .zoomIn, .zoomOut, .resetNorth, .layers, .toggleCard: .view
        case .palette, .directions, .gotoDashboard, .gotoDirections, .gotoLibrary, .gotoLookout, .gotoTimeline,
             .gotoOfflineMaps, .back, .close, .locate: .go
        }
    }

    /// The Mac's sidebar has the system's Show Sidebar (⌃⌘S), so ⌥⌘S isn't bound there.
    static func items(inMac menu: MacMenu) -> [Hotkey] { allCases.filter { $0.macMenu == menu && $0 != .toggleCard } }

    /// The pages ⌘1 to ⌘6 open, in the spec's order.
    static let gotoPages: [Hotkey] = [.gotoDashboard, .gotoDirections, .gotoLibrary, .gotoLookout, .gotoTimeline, .gotoOfflineMaps]

    static func items(in menu: Menu) -> [Hotkey] { allCases.filter { $0.menu == menu } }

    /// Guidance, the route preview and street view take only Esc.
    func isAllowed(immersive: Bool) -> Bool { !immersive || self == .close }
}
