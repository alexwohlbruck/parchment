#if DEBUG
import SwiftUI

/// `BuildingShadeSection.vue`: the 3D buildings' shadows, occlusion and edges, applied to the map live and not saved.
/// On iPad and Mac the map stays beside Settings; on iPhone, close Settings to see the result.
struct BuildingShadeSection: View {
    @Bindable private var tuner = ShadeTuner.shared

    var body: some View {
        SettingsSection("settings.developer.buildingShading.title", id: "building-shading") {
            toggle("enabled", "Enabled", description: "Turn the whole effect off to compare against plain extrusions.")
            ForEach(ShadeTuner.groups) { group in
                if let toggle = group.toggle { self.toggle(toggle.key, toggle.label) }
                ForEach(group.levers) { lever in
                    if !(group.toggle?.key == "followSun" && lever.key != ShadeTuner.intensity && tuner.isOn("followSun")) {
                        slider(lever, group: group.title)
                    }
                }
            }
            Button("Reset", systemImage: "arrow.counterclockwise") { tuner.reset() }
        } footer: {
            Text("settings.developer.buildingShading.description")
        }
    }

    private func toggle(_ key: String, _ label: String, description: String? = nil) -> some View {
        Toggle(isOn: Binding { tuner.isOn(key) } set: { tuner.toggles[key] = $0 }) {
            SettingsItem(title: Text(verbatim: label), description: description.map { Text(verbatim: $0) }, systemImage: "building.2")
        }
    }

    private func slider(_ lever: ShadeTuner.Lever, group: String) -> some View {
        VStack(alignment: .leading, spacing: 4) {
            LabeledContent {
                Text(verbatim: lever.format(tuner.value(lever.key))).monospacedDigit().foregroundStyle(.secondary)
            } label: {
                Text(verbatim: lever.label)
                Text(verbatim: group)
            }
            Slider(value: Binding { tuner.value(lever.key) } set: { tuner.set(lever.key, $0) }, in: lever.range, step: lever.step)
        }
    }
}
#endif
