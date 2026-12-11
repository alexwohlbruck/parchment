import SwiftUI

/// Measure's panel (`MeasureTool.vue`): the distance of an open path, or the area and perimeter of a closed one.
struct MeasureToolView: View {
    @Environment(MapToolsStore.self) private var store

    var body: some View {
        let locale = MapToolsStore.locale
        if store.effectiveMeasurePoints.count < 2 {
            Text("measure.empty").font(.subheadline).foregroundStyle(.secondary)
                .frame(minHeight: 44, alignment: .leading)
        } else if store.isMeasureClosed {
            VStack(spacing: 6) {
                MeasureReadout(label: "measure.area", value: store.units.area(store.areaSquareMeters, locale: locale), prominent: true) {
                    store.units.cycleArea(store.areaSquareMeters)
                }
                Divider()
                MeasureReadout(label: "measure.perimeter", value: store.units.distance(store.distanceMeters, locale: locale)) {
                    store.units.cycleDistance(store.distanceMeters)
                }
            }
        } else {
            MeasureReadout(label: "measure.distance", value: store.units.distance(store.distanceMeters, locale: locale), prominent: true) {
                store.units.cycleDistance(store.distanceMeters)
            }
        }
    }
}
