import ParchmentKit

/// What VoiceOver reads for the map and its pins (31i *Accessibility*).
enum MapAccessibility {
    static func label(camera: MapCamera, centredOn place: String?) -> String {
        let scale = MapZoomScale(zoom: camera.zoom).label
        guard let place else { return "\(t("map.title")), \(scale)" }
        return "\(t("watch.map.a11y.centredOn", ["place": place])), \(scale)"
    }

    static func pin(_ pin: MapPin, from here: Coordinates?) -> String {
        guard let here else { return pin.name }
        let units = WatchContextStore.shared.context?.settings.units ?? .device()
        return "\(pin.name), \(DistanceFormat.format(meters: pin.coordinates.meters(to: here), units: units))"
    }
}
