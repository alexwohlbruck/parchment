import MapLibre

extension MapCanvas.Coordinator {
    var attributions: [MapAttribution] {
        guard let mapView else { return [] }
        // The style keeps its sources in a set, so they come back in no fixed order.
        let sources = (mapView.style?.sources ?? [])
            .compactMap { $0 as? MLNTileSource }
            .flatMap(\.attributionInfos)
            .filter { !$0.isFeedbackLink }
            .map { MapAttribution(title: $0.title.string.trimmingCharacters(in: .whitespacesAndNewlines), url: $0.url) }
        return MapAttribution.list(meshCredits: mapView.meshCredits, sources: sources)
    }
}
