import ParchmentKit
import SwiftUI

/// `BatterySaverControl.vue`: a leaf while battery saver is on, which says why the map looks plainer.
struct BatterySaverControl: View {
    @State private var explains = false

    private let power = PowerStore.shared

    var body: some View {
        if power.saving {
            MapControlButton(label: t("powerSaver.indicator"), systemImage: "leaf.fill") { explains = true }
                .foregroundStyle(.green)
                .popover(isPresented: $explains) {
                    VStack(alignment: .leading, spacing: 4) {
                        Text("powerSaver.indicator").font(.headline)
                        Text("powerSaver.system").font(.subheadline).foregroundStyle(.secondary)
                    }
                    .fixedSize(horizontal: false, vertical: true)
                    .frame(width: 260, alignment: .leading)
                    .padding()
                    .presentationCompactAdaptation(.popover)
                }
                .transition(.opacity)
        }
    }
}
