import ParchmentKit
import SwiftUI

struct BehaviorPage: View {
    var section: String?

    @Bindable private var map = MapSettingsStore.shared
    @Bindable private var app = AppStore.shared
    @Environment(\.openURL) private var openURL

    var body: some View {
        SettingsForm(section: section) {
            SettingsSection("settings.behavior.language.title", id: "language") {
                Button {
                    if let url = URL(string: UIApplication.openSettingsURLString) { openURL(url) }
                } label: {
                    LabeledContent {
                        Text(verbatim: AppLanguage.current.name)
                    } label: {
                        SettingsItem(title: "palette.commands.updateLanguage.name",
                                     description: "palette.commands.updateLanguage.description",
                                     systemImage: "character.bubble")
                    }
                }
                .tint(.primary)
            }

            SettingsSection("settings.behavior.mapBehavior.title", id: "map-behavior") {
                Picker(selection: $map.projection) {
                    Text("palette.commands.mapProjection.arguments.projection.values.globe").tag(MapProjection.globe)
                    Text("palette.commands.mapProjection.arguments.projection.values.mercator").tag(MapProjection.mercator)
                } label: {
                    SettingsItem(title: "palette.commands.mapProjection.name",
                                 description: "palette.commands.mapProjection.description", systemImage: "globe", syncKey: "app.map.projection")
                }
                Toggle(isOn: $map.northUpSnap) {
                    SettingsItem(title: "settings.mapSettings.rotation.northUpSnap",
                                 description: "settings.mapSettings.rotation.northUpSnapDescription",
                                 systemImage: "location.north.line", syncKey: "app.map.northUpSnap")
                }
                Picker(selection: $map.gridSnapMode) {
                    Text("settings.mapSettings.rotation.gridSnapModeOff").tag(GridSnapMode.off)
                    Text("settings.mapSettings.rotation.gridSnapModeNorthUp").tag(GridSnapMode.northUp)
                    Text("settings.mapSettings.rotation.gridSnapModeAll").tag(GridSnapMode.all)
                } label: {
                    SettingsItem(title: "settings.mapSettings.rotation.gridSnap",
                                 description: "settings.mapSettings.rotation.gridSnapDescription",
                                 systemImage: "square.grid.2x2", syncKey: "app.map.gridSnapMode")
                }
                if AppPlatform.hasTrackpad {
                    Picker(selection: $map.pointerGestures) {
                        Text("settings.mapSettings.pointer.natural").tag(PointerGestures.natural)
                        Text("settings.mapSettings.pointer.classic").tag(PointerGestures.classic)
                    } label: {
                        SettingsItem(title: "settings.mapSettings.pointer.title", systemImage: "rectangle.and.hand.point.up.left",
                                     syncKey: "app.map.pointerGestures")
                    }
                }
            }

            SettingsSection("settings.mapSettings.location.title", id: "location") {
                Picker(selection: startupLocation) {
                    Text("settings.mapSettings.location.startup.lastVisited").tag(StartupLocation.lastVisited)
                    Text("settings.mapSettings.location.startup.locateMe").tag(StartupLocation.locateMe)
                } label: {
                    SettingsItem(title: "settings.mapSettings.location.startupLocation",
                                 description: "settings.mapSettings.location.startupLocationDescription",
                                 systemImage: "location", syncKey: "app.map.startupLocation")
                }
                Picker(selection: $map.locateFlySpeed) {
                    Text("settings.mapSettings.location.speed.instant").tag(LocateFlySpeed.instant)
                    Text("settings.mapSettings.location.speed.fast").tag(LocateFlySpeed.fast)
                    Text("settings.mapSettings.location.speed.normal").tag(LocateFlySpeed.normal)
                    Text("settings.mapSettings.location.speed.slow").tag(LocateFlySpeed.slow)
                } label: {
                    SettingsItem(title: "settings.mapSettings.location.locateFlySpeed",
                                 systemImage: "gauge.with.dots.needle.50percent", syncKey: "app.map.locateFlySpeed")
                }
            }

            if AppPlatform.recordsLocationInBackground { LocationRecordingSection() }

            LocationSharingSection()

            SettingsSection("settings.behavior.floorNumbering.title", id: "floor-numbering") {
                Picker(selection: $app.floorNumbering) {
                    Text("settings.behavior.floorNumbering.zeroBased").tag(FloorNumbering.zeroBased)
                    Text("settings.behavior.floorNumbering.oneBased").tag(FloorNumbering.oneBased)
                } label: {
                    SettingsItem(title: "settings.behavior.floorNumbering.system", systemImage: "square.3.layers.3d",
                                 syncKey: "app.general.floorNumbering")
                }
            }

            SettingsSection("settings.behavior.units.title", id: "units") {
                Picker(selection: $app.unitSystem) {
                    Text("settings.behavior.units.metric").tag(UnitSystem.metric)
                    Text("settings.behavior.units.imperial").tag(UnitSystem.imperial)
                } label: {
                    SettingsItem(title: "settings.behavior.units.system", systemImage: "ruler", syncKey: "account.unitSystem")
                }
            }

            BatterySaverSection()

            SettingsSection("settings.behavior.homeScreen.title", id: "home-screen") {
                Picker(selection: $app.homeSheetStart) {
                    Text("settings.behavior.homeScreen.search").tag(HomeSheetStart.search)
                    Text("settings.behavior.homeScreen.library").tag(HomeSheetStart.library)
                } label: {
                    SettingsItem(title: "settings.behavior.homeScreen.sheetStart",
                                 systemImage: "rectangle.bottomthird.inset.filled", syncKey: "app.general.homeSheetStart")
                }
            }
        }
        .pickerStyle(.menu)
        .navigationTitle("settings.behavior.title")
    }

    /// From URL behaves as Last visited and is never written here.
    private var startupLocation: Binding<StartupLocation> {
        Binding(
            get: { map.startupLocation.locatesAtLaunch ? .locateMe : .lastVisited },
            set: { map.startupLocation = $0 }
        )
    }
}
