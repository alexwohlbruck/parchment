import Foundation
import Observation
import ParchmentKit

/// Settings that follow the account: units, theme, map, the home sheet, layer appearances and whether the recovery
/// words are saved or their reminder snoozed, as the web's `app-preferences.store.ts` and `account-preferences.ts`.
@MainActor
final class PreferencesStore {
    static let shared = PreferencesStore()

    private let theme: ThemeStore
    private let map: MapSettingsStore
    private let app: AppStore
    private let appearances: LayerAppearanceStore
    private let identity: IdentityStore
    private let service: PreferencesService
    private(set) var sync: AccountSync!

    init(theme: ThemeStore = .shared, map: MapSettingsStore = .shared, app: AppStore = .shared,
         appearances: LayerAppearanceStore = .shared, identity: IdentityStore = .shared, deviceOnly: DeviceOnlyStore = .shared,
         service: PreferencesService = PreferencesService(), debounce: Duration = AccountSync.saveDebounce) {
        self.theme = theme
        self.map = map
        self.app = app
        self.appearances = appearances
        self.identity = identity
        self.service = service
        sync = AccountSync(sources: sources(), deviceOnly: deviceOnly, debounce: debounce) { [service] sections in
            try await service.save(Self.body(sections))
        }
    }

    /// Follows the session: adopts the account's settings once its user loads, and forgets them on sign-out.
    func follow(_ auth: AuthStore) {
        auth.onUser = { [weak self] user in
            guard let self else { return }
            if user == nil { signOut() } else { Task { await self.refresh() } }
        }
    }

    /// Takes the account's preferences: at launch, after sign-in, after the socket reopens, and on returning to the
    /// foreground in case it hasn't.
    func refresh() async {
        guard let preferences = await service.fetch() else { return }
        adopt(preferences)
    }

    /// Another device saved (`preferences:updated`); this launch's own saves come back with its origin and are skipped.
    func adoptPushed(_ payload: JSONValue) {
        guard var fields = payload.objectValue, fields["origin"]?.stringValue != PreferencesService.origin else { return }
        fields["origin"] = nil
        adopt(.object(fields))
    }

    func adopt(_ preferences: JSONValue) {
        sync.adopt(Self.sections(preferences)) { values in
            if let units = values[Path.unitSystem]?.stringValue, Validators.unitSystem(.string(units)) {
                app.unitSystem = UnitSystem(rawValue: units) ?? app.unitSystem
            }
            adoptTheme(SettingValidators.pickValid(Validators.theme, values[Path.theme]))
            adoptMap(SettingValidators.pickValid(Validators.map(), values[Path.map]))
            adoptGeneral(SettingValidators.pickValid(Validators.general, values[Path.general]))
            if let chosen = values[Path.layerAppearances]?.objectValue { appearances.adopt(chosen) }
            identity.adoptSecurity(values[Path.security])
        }
        AskPreferencesStore.shared.adopt(preferences["ask"])
    }

    func signOut() {
        sync.signOut()
    }

    // MARK: - Sections

    enum Path {
        static let unitSystem = "account.unitSystem"
        static let theme = "app.theme"
        static let map = "app.map"
        static let general = "app.general"
        static let layerAppearances = "app.layerAppearances"
        static let security = "app.security"
    }

    /// Each section as this device would send it: the account's copy with the fields this app owns replaced, so
    /// fields only the web has (`theme.radius`) are carried through.
    private func sources() -> [String: () -> JSONValue?] {
        [
            Path.unitSystem: { [app] in .string(app.unitSystem.rawValue) },
            Path.theme: { [weak self] in self?.owned(Path.theme, self?.themeFields ?? [:]) },
            Path.map: { [weak self] in self?.owned(Path.map, self?.mapFields ?? [:]) },
            Path.general: { [weak self] in self?.owned(Path.general, self?.generalFields ?? [:]) },
            Path.layerAppearances: { [appearances] in .object(appearances.chosen.mapValues(JSONValue.string)) },
            Path.security: { [identity] in identity.securitySection },
        ]
    }

    private func owned(_ section: String, _ fields: [String: JSONValue]) -> JSONValue {
        .object((sync?.account[section]?.objectValue ?? [:]).merging(fields) { _, own in own })
    }

    private var themeFields: [String: JSONValue] {
        ["accentColor": .string(theme.accentColor.rawValue), "colorScheme": .string(theme.colorScheme.rawValue)]
    }

    private var generalFields: [String: JSONValue] {
        ["homeSheetStart": .string(app.homeSheetStart.rawValue), "floorNumbering": .string(app.floorNumbering.rawValue)]
    }

    private var mapFields: [String: JSONValue] {
        var fields: [String: JSONValue] = [
            "basemap": .string(map.basemap.rawValue), "mapStyle": .string(map.mapStyle), "poiStyle": .string(map.poiStyle.rawValue),
            "projection": .string(map.projection.rawValue), "poiLabels": .bool(map.poiLabels), "roadLabels": .bool(map.roadLabels),
            "transitLabels": .bool(map.transitLabels), "placeLabels": .bool(map.placeLabels), "indoorMaps": .bool(map.indoorMaps),
            "northUpSnap": .bool(map.northUpSnap), "gridSnapMode": .string(map.gridSnapMode.rawValue),
            "pointerGestures": .string(map.pointerGestures.rawValue),
            "locateFlySpeed": .string(map.locateFlySpeed.rawValue), "startupLocation": .string(map.startupLocation.rawValue),
            "satelliteImagery": .array(map.satelliteImagery.map(JSONValue.string)),
        ]
        if map.compassChosen { fields["compass"] = .string(map.compass.rawValue) }
        if let zoom = map.zoomControl { fields["zoom"] = .string(zoom.rawValue) }
        return fields
    }

    private func adoptTheme(_ fields: [String: JSONValue]) {
        if let accent = fields["accentColor"]?.stringValue.flatMap(AccentColor.init) { theme.accentColor = accent }
        if let scheme = fields["colorScheme"]?.stringValue.flatMap(ColorSchemePreference.init) { theme.colorScheme = scheme }
    }

    private func adoptMap(_ fields: [String: JSONValue]) {
        func string(_ key: String) -> String? { fields[key]?.stringValue }
        func flag(_ key: String, _ set: (Bool) -> Void) { if let value = fields[key]?.boolValue { set(value) } }
        if let value = string("basemap").flatMap(Basemap.init) { map.basemap = value }
        if let value = string("mapStyle") { map.mapStyle = value }
        if let value = string("poiStyle").flatMap(PoiStyle.init) { map.poiStyle = value }
        if let value = string("projection").flatMap(MapProjection.init) { map.projection = value }
        flag("poiLabels") { map.poiLabels = $0 }
        flag("roadLabels") { map.roadLabels = $0 }
        flag("transitLabels") { map.transitLabels = $0 }
        flag("placeLabels") { map.placeLabels = $0 }
        flag("indoorMaps") { map.indoorMaps = $0 }
        flag("northUpSnap") { map.northUpSnap = $0 }
        if let value = string("gridSnapMode").flatMap(GridSnapMode.init) { map.gridSnapMode = value }
        if let value = string("pointerGestures").flatMap(PointerGestures.init) { map.pointerGestures = value }
        if let value = string("locateFlySpeed").flatMap(LocateFlySpeed.init) { map.locateFlySpeed = value }
        if let value = string("startupLocation").flatMap(StartupLocation.init) { map.startupLocation = value }
        if let value = fields["satelliteImagery"]?.stringArrayValue { map.satelliteImagery = value }
        if let value = string("compass").flatMap(CompassVisibility.init) { map.chooseCompass(value) }
        if let value = string("zoom").flatMap(ControlVisibility.init) { map.zoomControl = value }
    }

    private func adoptGeneral(_ fields: [String: JSONValue]) {
        if let value = fields["homeSheetStart"]?.stringValue.flatMap(HomeSheetStart.init) { app.homeSheetStart = value }
        if let value = fields["floorNumbering"]?.stringValue.flatMap(FloorNumbering.init) { app.floorNumbering = value }
    }

    // MARK: - Wire format

    /// `GET users/me/preferences` split into the synced sections.
    static func sections(_ preferences: JSONValue) -> [String: JSONValue] {
        var sections: [String: JSONValue] = [:]
        sections[Path.unitSystem] = preferences["unitSystem"]
        for path in [Path.theme, Path.map, Path.general, Path.layerAppearances, Path.security] {
            sections[path] = preferences["app"]?[String(path.dropFirst("app.".count))]
        }
        return sections
    }

    /// The `PUT` body: `app` sections under `app`, the unit system at the top level.
    static func body(_ sections: [String: JSONValue]) -> [String: JSONValue] {
        var body: [String: JSONValue] = [:]
        var app: [String: JSONValue] = [:]
        for (path, value) in sections {
            if path == Path.unitSystem { body["unitSystem"] = value }
            else if path.hasPrefix("app.") { app[String(path.dropFirst("app.".count))] = value }
        }
        if !app.isEmpty { body["app"] = .object(app) }
        return body
    }

    /// The web's `pickValid` validators for each section.
    enum Validators {
        static let unitSystem = SettingValidators.oneOf(UnitSystem.allCases.map(\.rawValue))
        static let theme: [String: SettingValidators.Validator] = [
            "accentColor": SettingValidators.oneOf(AccentColor.allCases.map(\.rawValue)),
            "colorScheme": SettingValidators.oneOf(ColorSchemePreference.allCases.map(\.rawValue)),
        ]
        static let general: [String: SettingValidators.Validator] = [
            "homeSheetStart": SettingValidators.oneOf(HomeSheetStart.allCases.map(\.rawValue)),
            "floorNumbering": SettingValidators.oneOf(FloorNumbering.allCases.map(\.rawValue)),
        ]

        /// Only the projections MapLibre draws (`ENGINE_PROJECTIONS[maplibre]`), so another engine's is dropped.
        static func map(styles: [String] = BasemapStyleService.shared.styleNames().map(\.id)) -> [String: SettingValidators.Validator] {
            [
                "basemap": SettingValidators.oneOf(Basemap.allCases.map(\.rawValue)),
                "mapStyle": SettingValidators.oneOf(styles),
                "poiStyle": SettingValidators.oneOf(PoiStyle.allCases.map(\.rawValue)),
                "projection": SettingValidators.oneOf([MapProjection.globe, .mercator].map(\.rawValue)),
                "poiLabels": SettingValidators.isBoolean, "roadLabels": SettingValidators.isBoolean,
                "transitLabels": SettingValidators.isBoolean, "placeLabels": SettingValidators.isBoolean,
                "indoorMaps": SettingValidators.isBoolean, "northUpSnap": SettingValidators.isBoolean,
                "gridSnapMode": SettingValidators.oneOf(GridSnapMode.allCases.map(\.rawValue)),
                "pointerGestures": SettingValidators.oneOf(PointerGestures.allCases.map(\.rawValue)),
                "locateFlySpeed": SettingValidators.oneOf(LocateFlySpeed.allCases.map(\.rawValue)),
                "startupLocation": SettingValidators.oneOf(StartupLocation.allCases.map(\.rawValue)),
                "satelliteImagery": SettingValidators.isStringArray,
                "compass": SettingValidators.oneOf(CompassVisibility.allCases.map(\.rawValue)),
                "zoom": SettingValidators.oneOf([ControlVisibility.always.rawValue, ControlVisibility.never.rawValue]),
            ]
        }
    }
}
