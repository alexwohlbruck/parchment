import MapLibre

extension MapCanvas.Coordinator {
    var attributions: [MapAttribution] {
        guard let sources = mapView?.style?.sources else { return [] }
        return sources
            .compactMap { $0 as? MLNTileSource }
            .flatMap(\.attributionInfos)
            .filter { !$0.isFeedbackLink }
            .map { MapAttribution(title: $0.title.string.trimmingCharacters(in: .whitespacesAndNewlines), url: $0.url) }
    }
}
