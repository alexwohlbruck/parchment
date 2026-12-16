import ParchmentKit
import SwiftUI

/// Maps on Mac: the map's controls and the weather live in the window's toolbar, where the titlebar takes clicks anyway, with zoom paired as
/// the floating column pairs it, and what the map shows paired after it. Catalyst draws a tinted toolbar button filled,
/// so each group clears the app's accent with `.tint(nil)`.
struct MacMapToolbar: ToolbarContent {
    @Environment(MapStore.self) private var map
    @Environment(WindowScope.self) private var scope
    @Environment(\.layoutMode) private var layout
    @Environment(\.isNarrowWindow) private var narrow
    private let layers = LayersStore.shared
    private let settings = MapSettingsStore.shared

    var body: some ToolbarContent {
        @Bindable var map = map
        // Added once there's a reading: an item that starts empty keeps its empty size in Catalyst's toolbar.
        if settings.weatherControl == .always, WeatherStore.shared.weather != nil {
            ToolbarItem(placement: .topBarLeading) { WeatherControl(inToolbar: true) }
        }

        ToolbarItem(placement: .topBarTrailing) {
            Button(t("map.controls.locate"), systemImage: map.isFollowingUser ? "location.fill" : "location") { map.locate() }
                .tint(nil)
        }

        ToolbarSpacer(.fixed, placement: .topBarTrailing)

        ToolbarItem(placement: .topBarTrailing) {
            let flat = map.pitch < 1
            Button(flat ? "map.controls.tilt3d" : "map.controls.flatten", systemImage: flat ? "view.3d" : "view.2d") {
                map.tilt(to: flat ? PitchControl.tilted : 0)
            }
            .help(Text(flat ? "map.controls.tilt3d" : "map.controls.flatten"))
            .tint(nil)
        }

        if settings.showsZoomControl(layout, narrow: narrow) {
            ToolbarSpacer(.fixed, placement: .topBarTrailing)
            ToolbarItem(placement: .topBarTrailing) {
                ControlGroup {
                    Button("map.controls.zoomOut", systemImage: "minus") { map.zoom(by: -1) }
                    Button("map.controls.zoomIn", systemImage: "plus") { map.zoom(by: 1) }
                }
                .tint(nil)
            }
        }

        ToolbarSpacer(.fixed, placement: .topBarTrailing)

        ToolbarItem(placement: .topBarTrailing) {
            ControlGroup {
                if StreetViewStore.hasCoverage(layers) {
                    let on = StreetViewStore.coverageVisible(layers)
                    Button(String(localized: "settings.mapSettings.controls.streetView"), systemImage: on ? "binoculars.fill" : "binoculars") {
                        layers.setGroupVisible(StreetViewStore.groupId, !on)
                    }
                    .help(String(localized: "settings.mapSettings.controls.streetView"))
                }
                Button(String(localized: "layers.title"), systemImage: "square.3.layers.3d") { map.isLayerSelectorOpen = true }
                    .help(String(localized: "layers.title"))
            }
            .tint(nil)
            .popover(isPresented: $map.isLayerSelectorOpen) {
                LayerSelector()
                    .windowScope(scope)
                    .frame(idealWidth: 400, idealHeight: 640)
            }
        }

        ToolbarSpacer(.fixed, placement: .topBarTrailing)

        ToolbarItem(placement: .topBarTrailing) {
            AccountMenu(size: 28, inToolbar: true)
                .menuIndicator(.hidden)
        }
        .sharedBackgroundVisibility(.hidden)
    }
}
