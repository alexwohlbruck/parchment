import SwiftUI

/// `StreetViewControl.vue`: switches the Street imagery coverage, shown by `controlSettings.streetView`.
struct StreetViewControl: View {
    private let layers = LayersStore.shared
    private let settings = MapSettingsStore.shared
    @Environment(MapStore.self) private var map

    var body: some View {
        let on = StreetViewStore.coverageVisible(layers)
        if StreetViewRules.controlShown(visibility, hasLayer: StreetViewStore.hasCoverage(layers), coverageVisible: on) {
            MapControlButton(label: String(localized: "settings.mapSettings.controls.streetView"), systemImage: on ? "binoculars.fill" : "binoculars",
                             isOn: on) {
                layers.setGroupVisible(StreetViewStore.groupId, !on)
            }
        }
    }

    private var visibility: ControlVisibility {
        settings.streetViewControl ?? StreetViewRules.defaultControl(width: map.screenWidth)
    }
}
