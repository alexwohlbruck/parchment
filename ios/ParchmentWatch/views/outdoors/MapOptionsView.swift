import ParchmentKit
import SwiftUI
import WatchKit

/// The map's options (31n): Standard or Outdoors, marking where you stand, and Backtrack.
struct MapOptionsView: View {
    @State private var outdoors = OutdoorsStore.shared
    @State private var backtrack = BacktrackStore.shared
    @State private var location = MapLocationService.shared
    @Environment(\.dismiss) private var dismiss

    var body: some View {
        List {
            Picker(t("watch.map.options"), selection: Binding(get: { outdoors.chosen }, set: { outdoors.choose($0) })) {
                Label(t("watch.map.style.standard"), systemImage: "map").tag(WatchMapStyle.standard)
                Label(t("watch.map.style.outdoors"), systemImage: "mountain.2").tag(WatchMapStyle.outdoors)
            }
            .pickerStyle(.inline)
            .labelsHidden()
            Section {
                Button {
                    MarkedLocationsStore.shared.markHere()
                    dismiss()
                } label: {
                    Label(t("watch.map.markLocation"), systemImage: "flag")
                }
                .disabled(location.fix == nil)
                if backtrack.isRecording {
                    Button {
                        backtrack.stop()
                    } label: {
                        Label(t("watch.backtrack.stop"), systemImage: "stop.circle")
                    }
                } else {
                    Button {
                        backtrack.start()
                        dismiss()
                    } label: {
                        Label(t("watch.backtrack.start"), systemImage: "record.circle")
                    }
                }
                if backtrack.canRetrace {
                    Button {
                        dismiss()
                        backtrack.retrace()
                    } label: {
                        Label(t("watch.backtrack.retrace"), systemImage: "arrow.uturn.backward")
                    }
                    .disabled(WatchGuidanceSession.shared.isActive)
                }
            }
        }
        .navigationTitle(t("watch.map.options"))
    }
}
