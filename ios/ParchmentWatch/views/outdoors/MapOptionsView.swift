import ParchmentKit
import SwiftUI
import WatchKit

/// The map's options (31n): marking where you stand, and Backtrack.
struct MapOptionsView: View {
    @State private var backtrack = BacktrackStore.shared
    @State private var location = MapLocationService.shared
    @Environment(\.dismiss) private var dismiss

    var body: some View {
        List {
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
