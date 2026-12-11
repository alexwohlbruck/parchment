import MapLibre

extension MapCanvas.Coordinator {
    var attributions: [MapAttribution] {
        // The style keeps its sources in a set, so they come back in no fixed order.
        guard let sources = mapView?.style?.sources else { return [] }
        return sources
            .compactMap { $0 as? MLNTileSource }
            .flatMap(\.attributionInfos)
            .filter { !$0.isFeedbackLink }
            .map { MapAttribution(title: $0.title.string.trimmingCharacters(in: .whitespacesAndNewlines), url: $0.url) }
            .sorted { $0.title.localizedStandardCompare($1.title) == .orderedAscending }
    }
}
