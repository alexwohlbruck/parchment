#if DEBUG
import SwiftUI

/// `BatteryRunSection.vue`: record battery drain through a navigation run and copy the result.
struct BatteryRunSection: View {
    private let run = BatteryRun.shared
    @Bindable private var power = PowerStore.shared
    @State private var copied = false

    var body: some View {
        SettingsSection("settings.developer.batteryRun.title", id: "battery-run") {
            Picker(selection: $power.choice) {
                ForEach(PowerSaver.allCases, id: \.self) { Text(verbatim: $0.rawValue).tag($0) }
            } label: {
                SettingsItem(title: Text(verbatim: "Battery saver"),
                             description: Text(verbatim: "Navigation's side of battery saver: normal caps the frame rate, extreme also turns 3D off."),
                             systemImage: "leaf")
            }
            SwiftUI.TimelineView(.periodic(from: .now, by: 1)) { context in
                LabeledContent {
                    Button(run.isRunning ? "Stop" : "Start", systemImage: run.isRunning ? "stop.fill" : "play.fill") {
                        run.isRunning ? run.stop() : run.start()
                    }
                    .actionButton()
                } label: {
                    SettingsItem(title: Text(verbatim: "Record"), description: Text(verbatim: progress(now: context.date)),
                                 systemImage: "battery.50percent")
                }
            }
            if let report = run.report() {
                VStack(alignment: .leading, spacing: 8) {
                    Text(verbatim: report).font(.caption.monospaced()).textSelection(.enabled)
                    Button(copied ? "Copied" : "Copy") {
                        UIPasteboard.general.string = report
                        copied = true
                    }
                }
            }
        } footer: {
            Text("settings.developer.batteryRun.description")
        }
    }

    private func progress(now: Date) -> String {
        let elapsed = run.startedAt.map { now.timeIntervalSince($0) } ?? run.readings.last?.t ?? 0
        let level = run.readings.last?.level.map { " · \(Int(($0 * 100).rounded()))%" } ?? ""
        return "\(BatteryReport.stopwatch(elapsed)) of \(BatteryReport.stopwatch(BatteryReport.runDuration))\(level)"
    }
}
#endif
