import ParchmentKit
import UIKit

/// The palette's global commands, as `command.store`'s registry builds them from `services/command/commands/*`, in
/// `COMMAND_ORDER`. Only commands the app has a feature for are listed; see 24f *as built*.
enum CommandCatalog {
    static func commands(router: Router = .shared, map: MapSettingsStore = .shared, theme: ThemeStore = .shared,
                         app: AppStore = .shared, power: PowerStore = .shared, store: CommandStore = .shared,
                         engines: MapEngineStore = .shared) -> [PaletteCommand] {
        [
            PaletteCommand(id: CommandStore.searchId, name: t("palette.commands.search.name"),
                           description: t("palette.commands.search.description"),
                           keywords: t("palette.commands.search.keywords"), systemImage: "magnifyingglass",
                           shortcut: .search,
                           arguments: [CommandArgument(id: "places", name: t("palette.commands.search.arguments.places.name"), options: { [] })],
                           run: { _ in }),
            PaletteCommand(id: "ask", name: t("palette.commands.ask.name"), description: t("palette.commands.ask.description"),
                           keywords: t("palette.commands.ask.keywords"), systemImage: "questionmark.bubble",
                           isAvailable: { AskStore.shared.isOffered }, run: { _ in router.push(.ask()) }),
            PaletteCommand(id: "goto", name: t("palette.commands.goto.name"), description: t("palette.commands.goto.description"),
                           systemImage: "chevron.forward.2",
                           arguments: [CommandArgument(id: "page", name: t("palette.commands.goto.arguments.page.name"),
                                                       options: { gotoPages.map(\.option) })],
                           run: { values in gotoPages.first { $0.option.value == values.first }.map { router.push($0.route) } }),
            PaletteCommand(id: "toggleTheme", name: t("palette.commands.toggleTheme.name"),
                           description: t("palette.commands.toggleTheme.description"),
                           keywords: t("palette.commands.toggleTheme.keywords"), systemImage: "circle.lefthalf.filled",
                           category: .appearance, run: { _ in theme.colorScheme = isDark(theme) ? .light : .dark }),
            PaletteCommand(id: "updateThemeColor", name: t("palette.commands.updateThemeColor.name"),
                           description: t("palette.commands.updateThemeColor.description"),
                           keywords: t("palette.commands.updateThemeColor.keywords"), systemImage: "paintpalette",
                           category: .appearance,
                           arguments: [CommandArgument(
                               id: "color", name: t("palette.commands.updateThemeColor.arguments.color.name"), kind: .color,
                               options: { AccentColor.allCases.map { ArgumentOption(value: $0.rawValue, name: t("settings.appearance.appTheme.color.values.\($0.rawValue)")) } },
                               selected: { theme.accentColor.rawValue })],
                           run: { values in values.first.flatMap(AccentColor.init(rawValue:)).map { theme.accentColor = $0 } }),
            PaletteCommand(id: "chooseMapEngine", name: t("palette.commands.chooseMapEngine.name"),
                           description: t("palette.commands.chooseMapEngine.description"), systemImage: "gearshape", category: .map,
                           arguments: [CommandArgument(id: "engine", name: t("palette.commands.chooseMapEngine.arguments.engine.name"),
                                                       options: { engineOptions }, selected: { map.engine.rawValue })],
                           isAvailable: { engines.isOffered },
                           run: { values in values.first.flatMap(MapEngineId.init(rawValue:)).map(engines.choose) }),
            choice("mapProjection", systemImage: "globe", argument: "projection",
                   values: ["globe", "mercator"].map { ($0, t("palette.commands.mapProjection.arguments.projection.values.\($0)")) },
                   selected: { map.projection.rawValue }) { map.projection = MapProjection(rawValue: $0) ?? map.projection },
            choice("mapStyle", systemImage: "map", argument: "style", values: BasemapStyleService.shared.styleNames().map { ($0.id, $0.name) },
                   selected: { map.mapStyle }) { map.mapStyle = $0 },
            PaletteCommand(id: "updateLanguage", name: t("palette.commands.updateLanguage.name"),
                           description: t("palette.commands.updateLanguage.description"),
                           keywords: t("palette.commands.updateLanguage.keywords"), systemImage: "character.bubble",
                           run: { _ in openAppSettings() }),
            toggle("toggle3dBuildings", systemImage: "building.2") { map.buildings3d.toggle() },
            toggle("toggle3dTerrain", systemImage: "mountain.2") { map.terrain3d.toggle() },
            toggle("toggle3dObjects", systemImage: "tree") { map.objects3d.toggle() },
            choice("mapShadows", systemImage: "sun.max", argument: "mode",
                   values: ShadowMode.allCases.map { ($0.rawValue, t("settings.mapSettings.configuration.shadows.values.\($0.rawValue)")) },
                   selected: { map.shadows.rawValue }) { map.shadows = ShadowMode(rawValue: $0) ?? map.shadows },
            toggle("toggleHdRoads", systemImage: "road.lanes") { map.hdRoads.toggle() },
            PaletteCommand(id: "toggleMapLabels", name: t("palette.commands.toggleMapLabels.name"),
                           description: t("palette.commands.toggleMapLabels.description"),
                           keywords: t("palette.commands.toggleMapLabels.keywords"), systemImage: "tag", category: .map,
                           arguments: [CommandArgument(id: "label", name: t("palette.commands.toggleMapLabels.arguments.label.name"), options: {
                               labels.map { ArgumentOption(value: $0.id, name: t("settings.mapSettings.configuration.\($0.id)"),
                                                           description: shownState(map[keyPath: $0.path])) }
                           })],
                           run: { values in labels.first { $0.id == values.first }.map { map[keyPath: $0.path].toggle() } }),
            PaletteCommand(id: "toggleMapControl", name: t("palette.commands.toggleMapControl.name"),
                           description: t("palette.commands.toggleMapControl.description"),
                           keywords: t("palette.commands.toggleMapControl.keywords"), systemImage: "rectangle.3.group", category: .map,
                           arguments: [CommandArgument(id: "control", name: t("palette.commands.toggleMapControl.arguments.control.name"), options: {
                               [ArgumentOption(value: "zoom", name: t("settings.mapSettings.controls.zoom"), description: shownState(map.showsZoomControl(layout))),
                                ArgumentOption(value: "compass", name: t("settings.mapSettings.controls.compass"), description: shownState(map.compass != .never))]
                           })],
                           run: { values in
                               switch values.first {
                               case "zoom": map.zoomControl = map.showsZoomControl(layout) ? .never : .always
                               case "compass": map.chooseCompass(map.compass == .never ? .always : .never)
                               default: break
                               }
                           }),
            choice("placeIconStyle", systemImage: "mappin.and.ellipse", argument: "style",
                   values: [("badge", t("settings.mapSettings.style.poiStyleBadge")), ("glyph", t("settings.mapSettings.style.poiStyleGlyph"))],
                   selected: { map.poiStyle.rawValue }) { map.poiStyle = PoiStyle(rawValue: $0) ?? map.poiStyle },
            toggle("toggleNorthUpSnap", systemImage: "location.north.line") { map.northUpSnap.toggle() },
            choice("gridSnap", systemImage: "square.grid.2x2", argument: "mode",
                   values: [(GridSnapMode.off, "gridSnapModeOff"), (.northUp, "gridSnapModeNorthUp"), (.all, "gridSnapModeAll")]
                       .map { ($0.0.rawValue, t("settings.mapSettings.rotation.\($0.1)")) },
                   selected: { map.gridSnapMode.rawValue }) { map.gridSnapMode = GridSnapMode(rawValue: $0) ?? map.gridSnapMode },
            choice("updateUnitSystem", category: .general, systemImage: "ruler", argument: "units",
                   values: UnitSystem.allCases.map { ($0.rawValue, t("settings.behavior.units.\($0.rawValue)")) },
                   selected: { app.unitSystem.rawValue }) { app.unitSystem = UnitSystem(rawValue: $0) ?? app.unitSystem },
            choice("batterySaver", category: .general, systemImage: "leaf", argument: "level",
                   values: PowerSaver.allCases.map { ($0.rawValue, t("settings.behavior.batterySaver.values.\($0.rawValue)")) },
                   selected: { power.choice.rawValue }) { power.choice = PowerSaver(rawValue: $0) ?? power.choice },
            PaletteCommand(id: "signOut", name: t("palette.commands.signOut.name"), description: t("palette.commands.signOut.description"),
                           keywords: t("palette.commands.signOut.keywords"), systemImage: "rectangle.portrait.and.arrow.right",
                           run: { _ in store.confirmingSignOut = true }),
        ]
    }

    /// The web's `gotoPages`, in its order.
    static let gotoPages: [(option: ArgumentOption, route: AppRoute)] = {
        func page(_ key: String, _ systemImage: String, _ route: AppRoute, library: Bool = false) -> (ArgumentOption, AppRoute) {
            (ArgumentOption(value: key, name: t("palette.commands.goto.pages.\(key)"),
                            description: library ? t("library.title") : nil, systemImage: systemImage), route)
        }
        return [
            page("map", "map", .map),
            page("dashboard", "square.grid.2x2", .dashboard),
            page("directions", "arrow.turn.up.right", .directions()),
            page("collections", "folder", .library(tab: .collections), library: true),
            page("routes", "point.topleft.down.to.point.bottomright.curvepath", .library(tab: .routes), library: true),
            page("trips", "bookmark", .library(tab: .trips), library: true),
            page("layers", "square.3.layers.3d", .library(tab: .layers), library: true),
            page("canvases", "map", .library(tab: .canvases), library: true),
            page("lookout", "binoculars", .lookout),
            page("timeline", "clock.arrow.circlepath", .timeline()),
            page("settings", "gearshape", .settings),
        ]
    }()

    private static let labels: [(id: String, path: ReferenceWritableKeyPath<MapSettingsStore, Bool>)] = [
        ("poiLabels", \.poiLabels), ("roadLabels", \.roadLabels), ("transitLabels", \.transitLabels), ("placeLabels", \.placeLabels),
    ]

    private static var layout: LayoutMode { MapStore.shared.layout }

    /// The app's language is chosen in its page in Settings.
    private static var engineOptions: [ArgumentOption] {
        [MapEngineId.maplibre, .ressel].map { engine in
            let key = "palette.commands.chooseMapEngine.arguments.engine.values.\(engine.rawValue)"
            return ArgumentOption(value: engine.rawValue, name: t("\(key).name"), description: t("\(key).description"))
        }
    }

    private static func openAppSettings() {
        if let url = URL(string: UIApplication.openSettingsURLString) { UIApplication.shared.open(url) }
    }

    private static func shownState(_ shown: Bool) -> String {
        t("palette.toggleState.\(shown ? "shown" : "hidden")")
    }

    private static func isDark(_ theme: ThemeStore) -> Bool {
        switch theme.colorScheme {
        case .dark: true
        case .light: false
        case .auto: UITraitCollection.current.userInterfaceStyle == .dark
        }
    }

    /// `toggleCommand` in `map-commands.ts`.
    private static func toggle(_ id: String, systemImage: String, action: @escaping () -> Void) -> PaletteCommand {
        PaletteCommand(id: id, name: t("palette.commands.\(id).name"), description: t("palette.commands.\(id).description"),
                       keywords: Localized.string("palette.commands.\(id).keywords"), systemImage: systemImage, category: .map,
                       run: { _ in action() })
    }

    /// A command with one list of values, the current one checked.
    private static func choice(_ id: String, category: CommandCategory = .map, systemImage: String, argument: String,
                               values: [(String, String)], selected: @escaping () -> String,
                               apply: @escaping (String) -> Void) -> PaletteCommand {
        let keywords = "palette.commands.\(id).keywords"
        return PaletteCommand(
            id: id, name: t("palette.commands.\(id).name"), description: t("palette.commands.\(id).description"),
            keywords: Localized.string(keywords), systemImage: systemImage, category: category,
            arguments: [CommandArgument(id: argument, name: t("palette.commands.\(id).arguments.\(argument).name"),
                                        options: { values.map { ArgumentOption(value: $0.0, name: $0.1) } }, selected: selected)],
            run: { values in values.first.map(apply) }
        )
    }
}
