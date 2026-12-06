import SwiftUI

struct AppearancePage: View {
    @Bindable private var theme = ThemeStore.shared
    @Bindable private var map = MapSettingsStore.shared

    private let styles = BasemapStyleService.shared

    var body: some View {
        Form {
            Section("settings.appearance.appTheme.title") {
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
                    Label("settings.appearance.appTheme.color.title", systemImage: "paintpalette")
                }
                .pickerStyle(.navigationLink)
            }

            Section("settings.appearance.appTheme.theme.title") {
                Picker("settings.appearance.appTheme.theme.title", selection: $theme.colorScheme) {
                    ForEach(ColorSchemePreference.allCases) { scheme in
                        Label(scheme.label, systemImage: scheme.systemImage).tag(scheme)
                    }
                }
                .pickerStyle(.inline)
                .labelsHidden()
            }

            Section("settings.mapSettings.configuration.title") {
                toggle("settings.mapSettings.configuration.3dBuildings", systemImage: "building.2", isOn: $map.buildings3d)
                toggle("settings.mapSettings.configuration.3dObjects", systemImage: "tree", isOn: $map.objects3d)
                Picker(selection: $map.shadows) {
                    ForEach(ShadowMode.allCases, id: \.self) { mode in
                        Text(LocalizedStringKey("settings.mapSettings.configuration.shadows.values.\(mode.rawValue)")).tag(mode)
                    }
                } label: {
                    Label("settings.mapSettings.configuration.shadows.title", systemImage: "sun.max")
                }
                .pickerStyle(.menu)
                toggle("settings.mapSettings.configuration.3dTerrain", note: "settings.mapSettings.configuration.experimental",
                       systemImage: "mountain.2", isOn: $map.terrain3d)
                toggle("settings.mapSettings.configuration.hdRoads", note: "settings.mapSettings.configuration.experimental",
                       systemImage: "road.lanes", isOn: $map.hdRoads)
                toggle("settings.mapSettings.configuration.indoorMaps", note: "settings.mapSettings.configuration.indoorMapsDescription",
                       systemImage: "door.left.hand.open", isOn: $map.indoorMaps)
                toggle("settings.mapSettings.configuration.poiLabels", systemImage: "info.circle", isOn: $map.poiLabels)
                toggle("settings.mapSettings.configuration.roadLabels", systemImage: "signpost.right", isOn: $map.roadLabels)
                toggle("settings.mapSettings.configuration.transitLabels", systemImage: "tram", isOn: $map.transitLabels)
                toggle("settings.mapSettings.configuration.placeLabels", systemImage: "mappin", isOn: $map.placeLabels)
            }

            Section("settings.mapSettings.style.title") {
                Picker(selection: $map.mapStyle) {
                    ForEach(styles.styleNames(), id: \.id) { style in
                        Text(verbatim: style.name).tag(style.id)
                    }
                } label: {
                    Label("settings.mapSettings.style.mapStyle", systemImage: "map")
                }
                .pickerStyle(.menu)

                Picker(selection: $map.poiStyle) {
                    Text("settings.mapSettings.style.poiStyleBadge").tag(PoiStyle.badge)
                    Text("settings.mapSettings.style.poiStyleGlyph").tag(PoiStyle.glyph)
                } label: {
                    Label("settings.mapSettings.style.poiStyle", systemImage: "mappin.and.ellipse")
                }
                .pickerStyle(.menu)
            }
        }
        .navigationTitle("settings.appearance.title")
    }

    private func toggle(_ title: LocalizedStringKey, note: LocalizedStringKey? = nil, systemImage: String, isOn: Binding<Bool>) -> some View {
        Toggle(isOn: isOn) {
            Label {
                Text(title)
                if let note { Text(note) }
            } icon: {
                Image(systemName: systemImage)
            }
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
