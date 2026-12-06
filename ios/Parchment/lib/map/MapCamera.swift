nonisolated struct MapCamera: Equatable, Sendable {
    var latitude: Double
    var longitude: Double
    var zoom: Double
    var bearing: Double = 0
    var pitch: Double = 0

    /// The web map store's first camera, over the Atlantic.
    static let `default` = MapCamera(latitude: 21.851187958608364, longitude: -44.808291513887866, zoom: 2)

    /// The web's `MAX_PITCH`; the engine stops at 60 unless told otherwise.
    static let maxPitch = 85.0

    /// `lat,lng,zoom[,bearing,pitch]`, or nil for anything else.
    init?(argument: String) {
        let parts = argument.split(separator: ",", omittingEmptySubsequences: false)
        let values = parts.compactMap { Double($0.trimmingCharacters(in: .whitespaces)) }
        guard [3, 5].contains(parts.count), values.count == parts.count else { return nil }
        self.init(latitude: values[0], longitude: values[1], zoom: values[2])
        if values.count == 5 {
            bearing = values[3]
            pitch = values[4]
        }
    }

    init(latitude: Double, longitude: Double, zoom: Double, bearing: Double = 0, pitch: Double = 0) {
        self.latitude = latitude
        self.longitude = longitude
        self.zoom = zoom
        self.bearing = bearing
        self.pitch = pitch
    }
}
