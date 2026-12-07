import Foundation

/// What the map shows over its basemap style, applied at runtime without a style reload.
struct MapLayerState: Equatable {
    var labels: [String: Bool]
    var basemapGroups: [String: Bool]
    var indoor: Bool
    var buildings3d: Bool
    var shadows: ShadowMode
    /// Each overlay style layer's visibility, by layer id.
    var overlays: [String: Bool]
    var dayNight: Bool
    var time: Date
    var isLiveTime: Bool
}
