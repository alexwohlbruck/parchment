@preconcurrency import MapLibre
import ParchmentKit
import UIKit

/// The line page's plain overlay (`route-isolation.service.ts`'s overlay branch and `stop-overlay.ts`).
nonisolated struct TransitRouteOverlay: Equatable, Sendable {
    struct Stop: Equatable, Sendable {
        var name: String
        var lat: Double
        var lng: Double
        /// The bullets its name carries where Portolan draws the line.
        var bullets: [DrawnRoute.Bullet] = []
    }

    /// `feedId/routeId`.
    var key: String
    var color: String?
    /// `[lng, lat]` pairs: the running span, else the whole shape.
    var line: [[Double]]?
    var stops: [Stop]
}

/// Draws the overlay from style-spec JSON, as the web hands MapLibre GL the same objects: the line in the route's
/// colour at the ribbons' width curve in the `route` slot, then the stops as circles with their names.
@MainActor
final class TransitRouteLayers {
    static let lineSourceId = "route-detail-shape"
    static let lineId = "route-detail-line"
    static let stopsSourceId = "route-detail-stops"
    static let circlesId = "route-detail-stops-circles"
    static let labelsId = "route-detail-stops-labels"
    private static let defaultColor = "#007cbf"

    private weak var style: MLNStyle?
    private var anchor: String?
    private var dark = false
    private var overlay: TransitRouteOverlay?

    func attach(to style: MLNStyle, styleJSON: String?, dark: Bool) {
        self.style = style
        self.dark = dark
        anchor = SelectedPlaceLayers.slotAnchors(styleJSON)["route"]
        draw()
    }

    func show(_ overlay: TransitRouteOverlay?) {
        guard overlay != self.overlay else { return }
        self.overlay = overlay
        draw()
    }

    private func draw() {
        guard let style else { return }
        clear(style)
        guard let overlay else { return }
        let color = overlay.color?.nilIfEmpty.map { $0.hasPrefix("#") ? $0 : "#\($0)" } ?? Self.defaultColor
        let below = anchor.flatMap { style.layer(withIdentifier: $0) == nil ? nil : $0 }
        if let line = overlay.line, line.count >= 2 {
            add(source: Self.lineSourceId, [
                "type": "geojson", "tolerance": 0, "buffer": 128,
                "data": ["type": "Feature", "properties": [:] as [String: Any],
                         "geometry": ["type": "LineString", "coordinates": GeoLine.densify(line)]],
            ], to: style)
            add(layer: [
                "id": Self.lineId, "type": "line", "source": Self.lineSourceId,
                "layout": ["line-cap": "round", "line-join": "round"],
                "paint": ["line-color": color, "line-width": Self.width, "line-opacity": 1],
            ], below: below, to: style)
        }
        guard !overlay.stops.isEmpty else { return }
        let last = overlay.stops.count - 1
        add(source: Self.stopsSourceId, [
            "type": "geojson",
            "data": ["type": "FeatureCollection", "features": overlay.stops.enumerated().map { index, stop in
                ["type": "Feature", "properties": ["name": stop.name, "isTerminus": index == 0 || index == last],
                 "geometry": ["type": "Point", "coordinates": [stop.lng, stop.lat]]] as [String: Any]
            }],
        ], to: style)
        let pin = style.layer(withIdentifier: SelectedPlaceLayers.pinLayerId) == nil ? nil : SelectedPlaceLayers.pinLayerId
        add(layer: [
            "id": Self.circlesId, "type": "circle", "source": Self.stopsSourceId,
            "paint": [
                "circle-radius": ["case", ["get", "isTerminus"], 6, 4],
                "circle-color": "#ffffff",
                "circle-stroke-width": ["case", ["get", "isTerminus"], 3, 2.5],
                "circle-stroke-color": color,
            ],
        ], below: pin, to: style)
        add(layer: [
            "id": Self.labelsId, "type": "symbol", "source": Self.stopsSourceId,
            "layout": [
                "text-field": ["get", "name"], "text-font": ["Geist SemiBold"], "text-size": 11,
                "text-offset": [1, 0], "text-anchor": "left", "text-allow-overlap": false, "text-max-width": 12,
            ],
            "paint": [
                "text-color": dark ? "#e9ebf2" : "#283043",
                "text-halo-color": dark ? "rgba(13,16,22,0.9)" : "rgba(255,255,255,0.9)",
                "text-halo-width": 1.6,
            ],
        ], below: pin, to: style)
    }

    /// The ribbons' zoom curve at unit class width (`widthExpr(1)`).
    private static let width: [Any] = ["interpolate", ["linear"], ["zoom"], 10, 1.0, 13, 2.0, 15, 3.0, 16, 3.6]

    private func add(source id: String, _ json: [String: Any], to style: MLNStyle) {
        do {
            try style.addSource(identifier: id, json: Self.text(json))
        } catch {
            assertionFailure("route overlay source \(id): \(error.localizedDescription)")
        }
    }

    private func add(layer json: [String: Any], below: String?, to style: MLNStyle) {
        do {
            try style.addLayer(json: Self.text(json), below: below)
        } catch {
            assertionFailure("route overlay layer: \(error.localizedDescription)")
        }
    }

    private static func text(_ json: [String: Any]) -> String {
        (try? JSONSerialization.data(withJSONObject: json)).flatMap { String(data: $0, encoding: .utf8) } ?? "{}"
    }

    private func clear(_ style: MLNStyle) {
        for id in [Self.labelsId, Self.circlesId, Self.lineId] {
            if let layer = style.layer(withIdentifier: id) { style.removeLayer(layer) }
        }
        for id in [Self.stopsSourceId, Self.lineSourceId] {
            if let source = style.source(withIdentifier: id) { style.removeSource(source) }
        }
    }
}
