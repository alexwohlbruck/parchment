import ParchmentKit
import Ressel

/// Shared by the handset and every CarPlay display.
struct ResselScene: Equatable {
    var theme: String
    var dark: Bool
    var terrain: Bool
    var shadows: Bool
    var indoor: Bool
    var parts: String

    init(variant: StyleVariant, terrain: Bool, shadows: Bool, buildings: Bool, guiding: Bool) {
        theme = variant.mapStyle
        dark = variant.flavor == .dark
        self.terrain = terrain
        self.shadows = shadows
        let settings = MapSettingsStore.shared
        indoor = settings.indoorMaps
        var names = ["places": settings.placeLabels, "nature": settings.placeLabels,
                     "roads": settings.roadLabels, "routes": settings.roadLabels,
                     "airports": settings.transitLabels && !guiding, "transport": settings.transitLabels && !guiding]
        for name in ["food", "shops", "culture", "health", "outdoors", "education", "lodging", "civic", "other"] {
            names[name] = settings.poiLabels && !guiding
        }
        parts = ResselDrawing.json(["navigationRoads": guiding, "landCover": true, "borders": true, "shading": true, "sky": true, "stars": true,
                                    "buildings": buildings, "facades": buildings, "landmarks": buildings,
                                    "trees": settings.objects3d && !PowerStore.shared.saving, "names": names] as [String: Any])
    }

    func apply(to map: ResselMap, replacing old: Self?) {
        if old == nil { map.paceRoads() }
        if theme != old?.theme || dark != old?.dark {
            map.setTheme(theme: theme, dark: dark)
            // The live demo uses a fixed sun and summer foliage.
            map.setSun(azimuth: 310, elevation: 60)
            map.setSeasons(seasons: "false")
        }
        if terrain != old?.terrain { map.setTerrain(on: terrain) }
        if shadows != old?.shadows { map.setShadows(on: shadows) }
        if indoor != old?.indoor {
            if indoor { map.showFloors(tiles: "") } else { map.hideFloors() }
        }
        if parts != old?.parts { map.showParts(what: parts) }
    }
}

final class ResselVehicle {
    private var last: VehiclePose?

    func draw(_ pose: VehiclePose?, on map: ResselMap) {
        defer { last = pose }
        guard let pose else {
            if last != nil { map.dropVehicle(vehicle: 1) }
            return
        }
        let at = pose.position
        if last?.model != pose.model || last?.color != pose.color {
            map.hidePlace()
            map.readyVehicleModel(model: 1, name: pose.model.rawValue)
            map.setVehicle(vehicle: 1, model: 1, paint: ResselDrawing.number(pose.color), lon: at.lng, lat: at.lat,
                           heading: pose.bearing, route: pose.routeMeasure != nil ? 2 : -1, along: pose.routeMeasure ?? 0)
        } else {
            map.moveVehicle(vehicle: 1, lon: at.lng, lat: at.lat, heading: pose.bearing, route: pose.routeMeasure != nil ? 2 : -1, along: pose.routeMeasure ?? 0)
        }
    }
}
