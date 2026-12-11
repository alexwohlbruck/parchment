import SwiftUI

struct AppearancePage: View {
    var section: String?

    @Bindable private var theme = ThemeStore.shared
    @Bindable private var map = MapSettingsStore.shared
    @Environment(\.layoutMode) private var layoutMode

    private let styles = BasemapStyleService.shared

    var body: some View {
        SettingsForm(section: section) {
            SettingsSection("settings.appearance.appTheme.title", id: "app-theme") {
                Picker(selection: $theme.accentColor) {
                    ForEach(AccentColor.allCases, id: \.self) { accent in
                        Label {
                            Text(accent.label)
                        } icon: {
                            AccentSwatch(accent: accent)
                        }
                        .tag(accent)
                    }
                } label: {
                    SettingsItem(title: "settings.appearance.appTheme.color.title", systemImage: "paintpalette", syncKey: "app.theme.accentColor")
                }
                .pickerStyle(.navigationLink)
            }

            SettingsSection("settings.appearance.appTheme.theme.title", id: "theme", syncKey: "app.theme.colorScheme") {
                Picker("settings.appearance.appTheme.theme.title", selection: $theme.colorScheme) {
                    ForEach(ColorSchemePreference.allCases) { scheme in
                        Label(scheme.label, systemImage: scheme.systemImage).tag(scheme)
                    }
                }
                .pickerStyle(.inline)
                .labelsHidden()
            }

            SettingsSection("settings.mapSettings.configuration.title", id: "configuration") {
                toggle("settings.mapSettings.configuration.3dBuildings", systemImage: "building.2", isOn: $map.buildings3d)
                toggle("settings.mapSettings.configuration.3dObjects", systemImage: "tree", isOn: $map.objects3d)
                toggle("settings.mapSettings.configuration.season.toggle", systemImage: "leaf", isOn: $map.seasons)
                Picker(selection: $map.shadows) {
                    ForEach(ShadowMode.allCases, id: \.self) { mode in
                        Text(mode.label).tag(mode)
                    }
                } label: {
                    SettingsItem(title: "settings.mapSettings.configuration.shadows.title", systemImage: "sun.max")
                }
                .pickerStyle(.menu)
                toggle("settings.mapSettings.configuration.3dTerrain", note: "settings.mapSettings.configuration.experimental",
                       systemImage: "mountain.2", isOn: $map.terrain3d)
                toggle("settings.mapSettings.configuration.hdRoads", note: "settings.mapSettings.configuration.experimental",
                       systemImage: "road.lanes", isOn: $map.hdRoads)
                toggle("settings.mapSettings.configuration.indoorMaps", note: "settings.mapSettings.configuration.indoorMapsDescription",
                       systemImage: "door.left.hand.open", syncKey: "app.map.indoorMaps", isOn: $map.indoorMaps)
                toggle("settings.mapSettings.configuration.poiLabels", systemImage: "info.circle", syncKey: "app.map.poiLabels", isOn: $map.poiLabels)
                toggle("settings.mapSettings.configuration.roadLabels", systemImage: "signpost.right", syncKey: "app.map.roadLabels", isOn: $map.roadLabels)
                toggle("settings.mapSettings.configuration.transitLabels", systemImage: "tram", syncKey: "app.map.transitLabels", isOn: $map.transitLabels)
                toggle("settings.mapSettings.configuration.placeLabels", systemImage: "mappin", syncKey: "app.map.placeLabels", isOn: $map.placeLabels)
            }

            SettingsSection("settings.mapSettings.controls.title", id: "controls") {
                Picker(selection: Binding(get: { map.compass }, set: { map.chooseCompass($0) })) {
                    ForEach(CompassVisibility.allCases, id: \.self) { visibility in
                        Text(visibility.label).tag(visibility)
                    }
                } label: {
                    SettingsItem(title: "settings.mapSettings.controls.compass", systemImage: "safari", syncKey: "app.map.compass")
                }
                .pickerStyle(.menu)
                Picker(selection: Binding(get: { map.showsZoomControl(layoutMode) ? ControlVisibility.always : .never },
                                          set: { map.zoomControl = $0 })) {
                    Text("settings.mapSettings.controls.visibility.always").tag(ControlVisibility.always)
                    Text("settings.mapSettings.controls.visibility.never").tag(ControlVisibility.never)
                } label: {
                    SettingsItem(title: "settings.mapSettings.controls.zoom", systemImage: "plus.magnifyingglass", syncKey: "app.map.zoom")
                }
                .pickerStyle(.menu)
                Picker(selection: $map.weatherControl) {
                    Text("settings.mapSettings.controls.visibility.always").tag(ControlVisibility.always)
                    Text("settings.mapSettings.controls.visibility.never").tag(ControlVisibility.never)
                } label: {
                    SettingsItem(title: "settings.mapSettings.controls.weather", systemImage: "cloud.sun")
                }
                .pickerStyle(.menu)
            }

            SettingsSection("settings.mapSettings.style.title", id: "style") {
                Picker(selection: $map.mapStyle) {
                    ForEach(styles.styleNames(), id: \.id) { style in
                        Text(verbatim: style.name).tag(style.id)
                    }
                } label: {
                    SettingsItem(title: "settings.mapSettings.style.mapStyle", systemImage: "map", syncKey: "app.map.mapStyle")
                }
                .pickerStyle(.menu)

                Picker(selection: $map.poiStyle) {
                    Text("settings.mapSettings.style.poiStyleBadge").tag(PoiStyle.badge)
                    Text("settings.mapSettings.style.poiStyleGlyph").tag(PoiStyle.glyph)
                } label: {
                    SettingsItem(title: "settings.mapSettings.style.poiStyle", systemImage: "mappin.and.ellipse", syncKey: "app.map.poiStyle")
                }
                .pickerStyle(.menu)

                NavigationLink(value: AppRoute.satelliteImagery) {
                    LabeledContent {
                        Text(verbatim: topImagery ?? "")
                    } label: {
                        SettingsItem(title: "settings.mapSettings.style.imagery.title", systemImage: "square.2.layers.3d", syncKey: "app.map.satelliteImagery")
                    }
                }
                .id("satellite-imagery")
            }
        }
        .navigationTitle("settings.appearance.title")
    }

    /// The stack's top source the user can see, by name.
    private var topImagery: String? {
        let available = ImageryStack.available(LayersStore.shared.library.layers, photorealistic: SatelliteImageryPage.photorealistic)
        return map.satelliteImagery.lazy.compactMap { id in available.first { $0.id == id }?.name }.first
    }

    private func toggle(_ title: LocalizedStringKey, note: LocalizedStringKey? = nil, systemImage: String, syncKey: String? = nil,
                        isOn: Binding<Bool>) -> some View {
        Toggle(isOn: isOn) {
            SettingsItem(title: title, description: note, systemImage: systemImage, syncKey: syncKey)
        }
    }
}

private struct AccentSwatch: View {
    let accent: AccentColor

    var body: some View {
        Circle()
            .fill(accent.swatch)
            .frame(width: 12, height: 12)
    }
}

private extension ColorSchemePreference {
    var systemImage: String {
        switch self {
        case .auto: "circle.lefthalf.filled"
        case .light: "sun.max"
        case .dark: "moon"
        }
    }
}

private extension ShadowMode {
    var label: LocalizedStringKey {
        switch self {
        case .off: "settings.mapSettings.configuration.shadows.values.off"
        case .tilted: "settings.mapSettings.configuration.shadows.values.tilted"
        case .always: "settings.mapSettings.configuration.shadows.values.always"
        }
    }
}

private extension CompassVisibility {
    var label: LocalizedStringKey {
        switch self {
        case .always: "settings.mapSettings.controls.visibility.always"
        case .whileRotating: "settings.mapSettings.controls.visibility.whileRotating"
        case .never: "settings.mapSettings.controls.visibility.never"
        }
    }
}
