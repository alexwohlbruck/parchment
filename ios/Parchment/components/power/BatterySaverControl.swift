import ParchmentKit
import SwiftUI

/// `BatterySaverControl.vue`: a leaf while battery saver is on, opening its settings. When only Low Power Mode has it
/// on, the leaf says so instead.
struct BatterySaverControl: View {
    static let section = "battery-saver"

    @Environment(Router.self) private var router
    @State private var explains = false

    private let power = PowerStore.shared

    var body: some View {
        Group {
            if power.saving {
                MapControlButton(label: t("powerSaver.indicator"), systemImage: "leaf.fill") {
                    if systemOnly { explains = true } else { router.push(.behavior(section: Self.section)) }
                }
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
        // The map changing look on its own needs a reason on screen.
        .onChange(of: power.fromBattery) { previous, next in
            guard next > previous, next > power.choice else { return }
            let percent = Int(((power.battery?.level ?? 0) * 100).rounded())
            BannerStore.shared.show(t("powerSaver.autoOn.\(next.rawValue)", ["percent": percent]), systemImage: "leaf.fill")
        }
    }

    private var systemOnly: Bool { power.choice == .off && power.fromBattery == .off }
}
