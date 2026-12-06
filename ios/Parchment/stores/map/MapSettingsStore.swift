import Foundation
import Observation

/// The map settings kept on this device, with the web map store's defaults.
@Observable
final class MapSettingsStore {
    static let shared = MapSettingsStore()

    private enum Key {
        static let mapStyle = "map-style"
        static let poiStyle = "map-poi-style"
        static let hdRoads = "map-hd-roads"
        static let projection = "map-projection"
        static let terrain3d = "map-terrain3d"
        static let objects3d = "map-objects3d"
    }

    var mapStyle: String { didSet { defaults.set(mapStyle, forKey: Key.mapStyle) } }
    var poiStyle: PoiStyle { didSet { defaults.set(poiStyle.rawValue, forKey: Key.poiStyle) } }
    var hdRoads: Bool { didSet { defaults.set(hdRoads, forKey: Key.hdRoads) } }
    var projection: MapProjection { didSet { defaults.set(projection.rawValue, forKey: Key.projection) } }
    var terrain3d: Bool { didSet { defaults.set(terrain3d, forKey: Key.terrain3d) } }
    var objects3d: Bool { didSet { defaults.set(objects3d, forKey: Key.objects3d) } }

    var poiLabels = true
    var roadLabels = true
    var transitLabels = true
    var placeLabels = true
    var indoorMaps = true
    var basemapGroups = LayerGroups.defaultBasemapGroups

    @ObservationIgnored private let defaults: UserDefaults

    init(defaults: UserDefaults = .standard) {
        self.defaults = defaults
        mapStyle = defaults.string(forKey: Key.mapStyle) ?? "charlotte"
        poiStyle = defaults.string(forKey: Key.poiStyle).flatMap(PoiStyle.init) ?? .badge
        hdRoads = defaults.object(forKey: Key.hdRoads) as? Bool ?? true
        projection = defaults.string(forKey: Key.projection).flatMap(MapProjection.init) ?? .globe
        terrain3d = defaults.object(forKey: Key.terrain3d) as? Bool ?? true
        objects3d = defaults.object(forKey: Key.objects3d) as? Bool ?? true
    }

    func variant(_ flavor: MapFlavor) -> StyleVariant {
        StyleVariant(mapStyle: mapStyle, flavor: flavor, poiStyle: poiStyle, hdRoads: hdRoads)
    }

    /// The label toggles by the group names in `layer-groups.json`.
    var labelGroups: [String: Bool] {
        ["poi": poiLabels, "roadLabels": roadLabels, "transit": transitLabels, "placeLabels": placeLabels]
    }
}
