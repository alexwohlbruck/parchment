import ParchmentKit
import SwiftUI

/// Maps on Mac: the map's controls live in the window's toolbar, where the titlebar takes clicks anyway.
struct MacMapToolbar: ToolbarContent {
    @Environment(MapStore.self) private var map
    @Environment(WindowScope.self) private var scope
    @Environment(\.layoutMode) private var layout
    @Environment(\.isNarrowWindow) private var narrow
    private let layers = LayersStore.shared
    private let settings = MapSettingsStore.shared

    var body: some ToolbarContent {
        @Bindable var map = map
        ToolbarItemGroup(placement: .primaryAction) {
            Button(t("map.controls.locate"), systemImage: map.isFollowingUser ? "location.fill" : "location") { map.locate() }

            let flat = map.pitch < 1
            Button { map.tilt(to: flat ? PitchControl.tilted : 0) } label: {
                Text(flat ? "map.controls.show3d" : "map.controls.show2d")
            }
            .help(Text(flat ? "map.controls.tilt3d" : "map.controls.flatten"))

            if StreetViewStore.hasCoverage(layers) {
                let on = StreetViewStore.coverageVisible(layers)
                Toggle(isOn: Binding(get: { on }, set: { layers.setGroupVisible(StreetViewStore.groupId, $0) })) {
                    Label(String(localized: "settings.mapSettings.controls.streetView"), systemImage: "binoculars")
                }
                .toggleStyle(.button)
                .help(String(localized: "settings.mapSettings.controls.streetView"))
            }
        }

        if settings.showsZoomControl(layout, narrow: narrow) {
        ToolbarItem(placement: .primaryAction) {
            ControlGroup {
                Button("map.controls.zoomOut", systemImage: "minus") { map.zoom(by: -1) }
                Button("map.controls.zoomIn", systemImage: "plus") { map.zoom(by: 1) }
            }
        }
        }

        ToolbarItem(placement: .primaryAction) {
            Button(String(localized: "layers.title"), systemImage: "square.3.layers.3d") { map.isLayerSelectorOpen = true }
                .help(String(localized: "layers.title"))
                .popover(isPresented: $map.isLayerSelectorOpen) {
                    LayerSelector()
                        .windowScope(scope)
                        .frame(idealWidth: 400, idealHeight: 640)
                }
        }

        ToolbarItem(placement: .primaryAction) {
            AccountMenu(size: 28, inToolbar: true)
        }
    }
}
