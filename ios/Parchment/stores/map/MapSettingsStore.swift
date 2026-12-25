import Foundation
import Observation

/// What the map draws under everything else.
nonisolated enum Basemap: String, CaseIterable, Sendable {
    case standard, hybrid, satellite
}

/// The map settings kept on this device, with the web map store's defaults.
@Observable
final class MapSettingsStore {
    static let shared = MapSettingsStore()

    private enum Key {
        static let engine = "map-engine"
        static let basemap = "map-basemap"
        static let streetViewControl = "map-control-street-view"
        static let mapStyle = "map-style"
        static let poiStyle = "map-poi-style"
        static let hdRoads = "map-hd-roads"
        static let projection = "map-projection"
        static let terrain3d = "map-terrain3d"
        static let buildings3d = "map-buildings3d"
        static let objects3d = "map-objects3d"
        static let seasons = "map-seasons"
        static let shadows = "map-shadows"
        static let poiLabels = "map-poi-labels"
        static let roadLabels = "map-road-labels"
        static let transitLabels = "map-transit-labels"
        static let placeLabels = "map-place-labels"
        static let indoorMaps = "map-indoor-maps"
        static let northUpSnap = "map-north-up-snap"
        static let gridSnapMode = "map-grid-snap-mode"
        static let pointerGestures = "map-pointer-gestures"
        static let startupLocation = "map-startup-location"
        static let locateFlySpeed = "map-locate-fly-speed"
        static let satelliteImagery = "map-satellite-imagery"
        static let compass = "map-compass"
        static let compassChosen = "map-compass-chosen"
        static let zoomControl = "map-control-zoom"
        static let weatherControl = "map-control-weather"
    }

    /// The engine asked for; `MapEngineStore` says which one runs.
    var engine: MapEngineId { didSet { defaults.set(engine.rawValue, forKey: Key.engine) } }
    var basemap: Basemap { didSet { defaults.set(basemap.rawValue, forKey: Key.basemap) } }
    var mapStyle: String { didSet { defaults.set(mapStyle, forKey: Key.mapStyle) } }
    var poiStyle: PoiStyle { didSet { defaults.set(poiStyle.rawValue, forKey: Key.poiStyle) } }
    var hdRoads: Bool { didSet { defaults.set(hdRoads, forKey: Key.hdRoads) } }
    var projection: MapProjection { didSet { defaults.set(projection.rawValue, forKey: Key.projection) } }
    /// Raised ground with flat buildings reads as a bug, so terrain brings the buildings with it.
    var terrain3d: Bool {
        didSet {
            defaults.set(terrain3d, forKey: Key.terrain3d)
            if terrain3d && !buildings3d { buildings3d = true }
        }
    }
    var buildings3d: Bool {
        didSet {
            defaults.set(buildings3d, forKey: Key.buildings3d)
            if !buildings3d && terrain3d { terrain3d = false }
        }
    }
    var objects3d: Bool { didSet { defaults.set(objects3d, forKey: Key.objects3d) } }
    /// The plants turn with the year.
    var seasons: Bool { didSet { defaults.set(seasons, forKey: Key.seasons) } }
    var shadows: ShadowMode { didSet { defaults.set(shadows.rawValue, forKey: Key.shadows) } }
    var poiLabels: Bool { didSet { defaults.set(poiLabels, forKey: Key.poiLabels) } }
    var roadLabels: Bool { didSet { defaults.set(roadLabels, forKey: Key.roadLabels) } }
    var transitLabels: Bool { didSet { defaults.set(transitLabels, forKey: Key.transitLabels) } }
    var placeLabels: Bool { didSet { defaults.set(placeLabels, forKey: Key.placeLabels) } }
    var indoorMaps: Bool { didSet { defaults.set(indoorMaps, forKey: Key.indoorMaps) } }
    var northUpSnap: Bool { didSet { defaults.set(northUpSnap, forKey: Key.northUpSnap) } }
    var gridSnapMode: GridSnapMode { didSet { defaults.set(gridSnapMode.rawValue, forKey: Key.gridSnapMode) } }
    var pointerGestures: PointerGestures { didSet { defaults.set(pointerGestures.rawValue, forKey: Key.pointerGestures) } }
    var startupLocation: StartupLocation { didSet { defaults.set(startupLocation.rawValue, forKey: Key.startupLocation) } }
    var locateFlySpeed: LocateFlySpeed { didSet { defaults.set(locateFlySpeed.rawValue, forKey: Key.locateFlySpeed) } }
    /// The aerial imagery, top first. Synced from the account; the apps have no editor for it yet.
    var satelliteImagery: [String] { didSet { defaults.set(satelliteImagery, forKey: Key.satelliteImagery) } }

    private(set) var compass: CompassVisibility { didSet { defaults.set(compass.rawValue, forKey: Key.compass) } }
    /// Only a compass the user picked syncs, so a device's default never overrides another's.
    private(set) var compassChosen: Bool { didSet { defaults.set(compassChosen, forKey: Key.compassChosen) } }

    /// `controlSettings.streetView`, nil until chosen so the size default applies.
    var streetViewControl: ControlVisibility? { didSet { defaults.set(streetViewControl?.rawValue, forKey: Key.streetViewControl) } }

    /// `controlSettings.zoom`, nil until chosen so the layout's default applies. Only a chosen value syncs.
    var zoomControl: ControlVisibility? { didSet { defaults.set(zoomControl?.rawValue, forKey: Key.zoomControl) } }

    /// `controlSettings.weather`: Always or Never. Kept on the device, as on the web.
    var weatherControl: ControlVisibility { didSet { defaults.set(weatherControl.rawValue, forKey: Key.weatherControl) } }

    @ObservationIgnored private let defaults: UserDefaults

    init(defaults: UserDefaults = .standard) {
        self.defaults = defaults
        func flag(_ key: String) -> Bool { defaults.object(forKey: key) as? Bool ?? true }
        engine = defaults.string(forKey: Key.engine).flatMap(MapEngineId.init) ?? .maplibre
        basemap = defaults.string(forKey: Key.basemap).flatMap(Basemap.init) ?? .standard
        mapStyle = defaults.string(forKey: Key.mapStyle) ?? "charlotte"
        poiStyle = defaults.string(forKey: Key.poiStyle).flatMap(PoiStyle.init) ?? .badge
        hdRoads = flag(Key.hdRoads)
        projection = defaults.string(forKey: Key.projection).flatMap(MapProjection.init) ?? .globe
        terrain3d = flag(Key.terrain3d)
        buildings3d = flag(Key.buildings3d)
        objects3d = flag(Key.objects3d)
        seasons = flag(Key.seasons)
        shadows = defaults.string(forKey: Key.shadows).flatMap(ShadowMode.init) ?? .default
        poiLabels = flag(Key.poiLabels)
        roadLabels = flag(Key.roadLabels)
        transitLabels = flag(Key.transitLabels)
        placeLabels = flag(Key.placeLabels)
        indoorMaps = flag(Key.indoorMaps)
        northUpSnap = flag(Key.northUpSnap)
        gridSnapMode = defaults.string(forKey: Key.gridSnapMode).flatMap(GridSnapMode.init) ?? .northUp
        pointerGestures = defaults.string(forKey: Key.pointerGestures).flatMap(PointerGestures.init) ?? .natural
        startupLocation = defaults.string(forKey: Key.startupLocation).flatMap(StartupLocation.init) ?? .lastVisited
        locateFlySpeed = defaults.string(forKey: Key.locateFlySpeed).flatMap(LocateFlySpeed.init) ?? .normal
        satelliteImagery = defaults.stringArray(forKey: Key.satelliteImagery) ?? ImageryStack.defaultStack
        let compass = defaults.string(forKey: Key.compass).flatMap(CompassVisibility.init) ?? .whileRotating
        self.compass = compass
        compassChosen = defaults.object(forKey: Key.compassChosen) as? Bool ?? (compass != .whileRotating)
        streetViewControl = defaults.string(forKey: Key.streetViewControl).flatMap(ControlVisibility.init)
        zoomControl = defaults.string(forKey: Key.zoomControl).flatMap(ControlVisibility.init)
        weatherControl = defaults.string(forKey: Key.weatherControl).flatMap(ControlVisibility.init) ?? .always
    }

    func showsZoomControl(_ layout: LayoutMode, narrow: Bool = false) -> Bool {
        layout.zoomControlShown(chosen: zoomControl.map { $0 == .always }, narrow: narrow)
    }

    func chooseCompass(_ visibility: CompassVisibility) {
        compass = visibility
        compassChosen = true
    }

    func variant(_ flavor: MapFlavor) -> StyleVariant {
        StyleVariant(mapStyle: mapStyle, flavor: flavor, poiStyle: poiStyle, hdRoads: hdRoads)
    }

    /// The selector's Labels row: on while either is, and switching it sets both.
    var labels: Bool {
        get { roadLabels || placeLabels }
        set {
            roadLabels = newValue
            placeLabels = newValue
        }
    }

    /// The label toggles by the group names in `layer-groups.json`.
    var labelGroups: [String: Bool] {
        ["poi": poiLabels, "roadLabels": roadLabels, "transit": transitLabels, "placeLabels": placeLabels]
    }
}
