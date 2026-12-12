import ParchmentKit
import SwiftUI

/// *Guide on* (31k): per mode, whether Start guides on this watch or the phone in reach, and whether the watch carries
/// on when the phone goes out of reach.
struct GuidanceSettingsView: View {
    @State private var settings = WatchGuidanceSettings.shared

    var body: some View {
        List {
            ForEach(WatchModes.all, id: \.self) { mode in
                Section {
                    Picker(t("watch.settings.guideOn.title"), selection: Binding(get: { settings.guideOn(mode) },
                                                                                 set: { settings.setGuideOn($0, for: mode) })) {
                        Text(t("watch.settings.guideOn.watch")).tag(GuidanceOwner.watch)
                        Text(t("watch.settings.guideOn.phone")).tag(GuidanceOwner.phone)
                    }
                    if WatchGuidancePolicy.canContinueOnWatch(mode) {
                        Toggle(t("watch.settings.continueOnWatch"), isOn: Binding(get: { settings.continuesOnWatch(mode) },
                                                                                  set: { settings.setContinuesOnWatch($0, for: mode) }))
                    }
                } header: {
                    Label(t("directions.preferences.modes.\(mode)"), systemImage: WatchModes.symbol(mode))
                }
            }
        }
        .navigationTitle(Text(t("watch.settings.guideOn.title")))
    }
}
