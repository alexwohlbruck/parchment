import SwiftUI

/// Circle's panel (`RadiusTool.vue`): the radius, its circumference and area.
struct RadiusToolView: View {
    @Environment(MapToolsStore.self) private var store

    var body: some View {
        let locale = MapToolsStore.locale
        let radius = store.radiusMeters
        if store.radiusCenter == nil || radius == 0 {
            Text(store.radiusCenter == nil ? "radius.empty" : "radius.clickToConfirm")
                .font(.subheadline).foregroundStyle(.secondary)
                .frame(minHeight: 44, alignment: .leading)
        } else {
            VStack(spacing: 6) {
                MeasureReadout(label: "radius.radius", value: store.units.distance(radius, locale: locale), prominent: true) {
                    store.units.cycleDistance(radius)
                }
                Divider()
                MeasureReadout(label: "radius.circumference", value: store.units.distance(Measure.circumference(radius), locale: locale)) {
                    store.units.cycleDistance(radius)
                }
                Divider()
                MeasureReadout(label: "measure.area", value: store.units.area(Measure.circleArea(radius), locale: locale)) {
                    store.units.cycleArea(Measure.circleArea(radius))
                }
            }
        }
    }
}
