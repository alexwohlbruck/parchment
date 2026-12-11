import Foundation

/// What each of 24c's shortcuts does. The menus, the palette and the `/` key all run them through here.
enum HotkeyService {
    static func isEnabled(_ shortcut: Hotkey, router: Router = .shared, commands: CommandStore = .shared) -> Bool {
        let immersive = [.immersive, .hiddenUI].contains(router.route.container)
        guard shortcut.isAllowed(immersive: immersive) else { return false }
        switch shortcut {
        case .palette: return commands.hasKeyboard || MapStore.shared.layout == .wide
        case .back: return router.street != nil || router.canGoBack || (router.isSettingsInline && !router.settingsPath.isEmpty)
        case .resetNorth: return MapStore.shared.isRotatedOrPitched
        default: return true
        }
    }

    static func run(_ shortcut: Hotkey, router: Router = .shared, commands: CommandStore = .shared, map: MapStore = .shared) {
        guard isEnabled(shortcut, router: router, commands: commands) else { return }
        switch shortcut {
        case .palette: commands.isPaletteOpen ? commands.closePalette() : commands.openPalette()
        case .search:
            commands.closePalette()
            if router.isContentOpen || router.isSettingsInline || router.route != .map { router.home() }
            commands.requestSearchFocus()
        case .settings: router.push(.settings)
        case .directions:
            if let directions = commands.contextual(id: "place.directions") { directions.run([]) } else { router.push(.directions()) }
        case .gotoDashboard: router.push(.dashboard)
        case .gotoDirections: router.push(.directions())
        case .gotoLibrary: router.push(.library(tab: .collections))
        case .gotoLookout: router.push(.lookout)
        case .gotoTimeline: router.push(.timeline())
        case .gotoOfflineMaps: router.push(.offlineMaps)
        case .back:
            if !router.settingsPath.isEmpty, router.isSettingsInline { router.settingsPath.removeLast() } else { router.back() }
        case .close: escape(router: router, commands: commands, map: map)
        case .zoomIn: map.zoom(by: 1)
        case .zoomOut: map.zoom(by: -1)
        case .locate: map.locate()
        case .resetNorth: map.resetNorth()
        case .layers: map.isLayerSelectorOpen = true
        case .toggleCard: commands.requestCardToggle()
        }
    }

    /// Esc steps out of whatever is on top: the palette, the layers popover, search, street view, Settings, then the
    /// open page. Guidance keeps it for its own menu (24e).
    private static func escape(router: Router, commands: CommandStore, map: MapStore) {
        if commands.escape() { return }
        if map.isLayerSelectorOpen { return map.isLayerSelectorOpen = false }
        if commands.isSearchActive { return commands.requestSearchEscape() }
        if router.street != nil { return router.back() }
        if router.immersive != nil {
            commands.immersiveEscape?()
            return
        }
        if router.isSettingsInline || router.isContentOpen {
            router.canGoBack ? router.back() : router.home()
        }
    }
}
