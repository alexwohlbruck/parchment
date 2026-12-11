import ParchmentKit
import SwiftUI

/// `RouteClimbList.vue` as a list section: each climb a row the host list selects, which glows on the map and is framed.
struct RouteClimbSection: View {
    let geometry: [[Double]]
    let elevation: [Double]?

    private let store = RouteInsightsStore.shared

    var body: some View {
        let climbs = Climbs.detect(ElevationProfile.profile(geometry, elevation: elevation))
        if !climbs.isEmpty {
            Section {
                ForEach(climbs.indices, id: \.self) { index in
                    row(climbs[index]).tag(index)
                }
            } header: {
                Text("library.routeInsights.climbs").textCase(nil)
            }
            .onChange(of: store.selectedClimb) { _, index in show(index.flatMap { climbs.indices.contains($0) ? climbs[$0] : nil }) }
            .onChange(of: geometry) { store.selectedClimb = nil }
        }
    }

    private func row(_ climb: Climbs.Climb) -> some View {
        let units = AppStore.shared.unitSystem
        return LabeledContent {
            if let label = climb.categoryLabel { Text(verbatim: label) }
        } label: {
            Text(verbatim: t("library.routeInsights.climb", ["distance": DistanceFormat.format(meters: climb.length, units: units),
                                                             "grade": String(format: "%.1f%%", climb.averageGrade)]))
            Text(verbatim: t("library.routeInsights.climbDetail", [
                "gain": OsmTagRows.elevation(climb.gain, metric: units == .metric),
                "grade": "\(Int(climb.maxGrade.rounded()))%",
                "distance": DistanceFormat.format(meters: climb.startDistance, units: units),
            ]))
        }
        .monospacedDigit()
    }

    private func show(_ climb: Climbs.Climb?) {
        guard let climb else { return store.highlight = nil }
        let stretch = RouteTrack.sliceAlong(geometry, RouteTrack.cumulativeDistances(geometry), from: climb.startDistance, to: climb.endDistance)
        store.highlight = stretch
        MapStore.shared.fit(stretch.map { Coordinates(lat: $0[1], lng: $0[0]) }, maxZoom: 22)
    }
}

extension Climbs.Climb {
    /// `Cat 3`, `HC`, or nothing for a climb too small to categorise.
    var categoryLabel: String? {
        switch category {
        case .hc: t("library.routeInsights.categoryHC")
        case let category?: t("library.routeInsights.category", ["category": category.rawValue])
        case nil: nil
        }
    }
}
