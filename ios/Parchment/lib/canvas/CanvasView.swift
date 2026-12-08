import Foundation

/// `canvas-view.ts`: the box a canvas opens fitted to.
nonisolated enum CanvasView {
    /// Visible marks and inline data; not remote data, collections or routes.
    static func contentBounds(_ body: CanvasBody) -> [Double]? {
        let marks = body.annotations.filter { $0.visible != false }.compactMap { AnnotationFeatures.feature($0) }
        let data = body.layers.filter { $0.kind == .data && $0.visible && $0.url == nil }.flatMap(\.features).filter { $0["geometry"] != nil && $0["geometry"] != .null }
        let features = marks + data
        return features.isEmpty ? nil : GeoJSONBounds.of(features)
    }
}
