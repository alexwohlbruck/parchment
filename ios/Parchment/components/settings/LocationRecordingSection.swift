import ParchmentKit
import SwiftUI

/// Settings → Behavior → Location history (18d), laid out as iOS's Significant Locations: a switch with its status,
/// the detail and pause rows while on, what's waiting to upload, and the privacy promise as the footer.
struct LocationRecordingSection: View {
    private let store = LocationRecordingStore.shared
    private let sharing = LocationSharingStore.shared
    @State private var confirmingDelete = false
    @Environment(\.openURL) private var openURL

    var body: some View {
        SettingsSection("locationRecording.sectionTitle", id: "location-history") {
            Toggle(isOn: Binding(get: { store.settings.enabled }, set: { on in Task { await store.setEnabled(on) } })) {
                Label {
                    VStack(alignment: .leading, spacing: 2) {
                        Text("locationRecording.title")
                        Text(verbatim: statusLine)
                            .font(.footnote)
                            .foregroundStyle(statusIsProblem ? AnyShapeStyle(.orange) : AnyShapeStyle(.secondary))
                            .contentTransition(.opacity)
                    }
                } icon: {
                    RowIcon(systemImage: "point.topleft.down.to.point.bottomright.curvepath")
                }
            }
            .disabled(!store.hasTracker || store.isTurningOn)

            if !store.hasTracker {
                NavigationLink(value: AppRoute.integrations(capability: "locationHistory")) {
                    SettingsItem(title: "timeline.noIntegration.title", systemImage: "link")
                }
            } else if needsSettings {
                Button("backgroundLocation.settings.open") { store.openSettings() }
            }

            if store.settings.enabled && store.hasTracker {
                Picker(selection: Binding(get: { store.settings.mode }, set: { store.setMode($0) })) {
                    modeLabel(.routes).tag(RecordingMode.routes)
                    modeLabel(.places).tag(RecordingMode.places)
                } label: {
                    SettingsItem(title: "locationRecording.detail.title", systemImage: "slider.horizontal.3")
                }
                .pickerStyle(.navigationLink)

                if store.settings.isPaused(at: .now) {
                    Button { store.resume() } label: {
                        SettingsItem(title: "locationRecording.resume", systemImage: "play")
                    }
                    .tint(.primary)
                } else {
                    Menu {
                        Button("locationRecording.pauseFor.1h") { store.pause(until: .now.addingTimeInterval(3600)) }
                        Button("locationRecording.pauseFor.tomorrow") { store.pause(until: Self.tomorrowMorning) }
                        Button("locationRecording.pauseFor.untilResumed") { store.pause(until: nil) }
                    } label: {
                        SettingsItem(title: "locationRecording.pause", systemImage: "pause")
                    }
                    .tint(.primary)
                }
            }

            if store.waiting > 0 {
                Button { Task { await store.uploadNow() } } label: {
                    LabeledContent {
                        Text(verbatim: t("locationRecording.queue.count", ["n": store.waiting], count: store.waiting))
                            .monospacedDigit()
                            .contentTransition(.numericText())
                    } label: {
                        SettingsItem(title: "locationRecording.queue.title", description: "locationRecording.queue.upload", systemImage: "icloud.and.arrow.up")
                    }
                }
                .tint(.primary)
                .swipeActions {
                    Button("locationRecording.queue.delete", role: .destructive) { confirmingDelete = true }
                }
            }

            if store.settings.enabled || store.hasTracker || sharing.activeCount > 0 {
                Button { store.openSettings() } label: {
                    LabeledContent {
                        Text(backgroundState)
                    } label: {
                        SettingsItem(title: "backgroundLocation.title", systemImage: "location")
                        if let usedBy { Text(verbatim: usedBy) }
                    }
                }
                .tint(.primary)
            }

            if let tracker = store.trackerURL {
                Button { openURL(tracker) } label: {
                    LabeledContent {
                        Text(verbatim: tracker.host() ?? tracker.absoluteString)
                    } label: {
                        SettingsItem(title: "locationRecording.openTracker", systemImage: "arrow.up.forward.app")
                    }
                }
                .tint(.primary)
            }
        } footer: {
            Text("locationRecording.privacy")
        }
        .animation(.smooth, value: store.settings)
        .confirmationDialog(Text(verbatim: t("locationRecording.queue.deleteConfirm", ["n": store.waiting], count: store.waiting)), isPresented: $confirmingDelete,
                            titleVisibility: .visible) {
            Button("locationRecording.queue.delete", role: .destructive) { Task { await store.deleteWaiting() } }
        }
    }

    private func modeLabel(_ mode: RecordingMode) -> some View {
        VStack(alignment: .leading) {
            Text(t("locationRecording.detail.\(mode.rawValue)"))
            Text(LocalizedStringKey(mode == .routes ? "locationRecording.detail.routesHint" : "locationRecording.detail.placesHint"))
                .font(.footnote)
                .foregroundStyle(.secondary)
        }
    }

    private var statusLine: String {
        switch store.status {
        case .off: t("locationRecording.descriptionOff")
        case .needsTracker: t("locationRecording.status.needsTracker")
        case .needsAlways: t("locationRecording.status.needsAlways")
        case .needsPrecise: t("locationRecording.status.needsPrecise")
        case .trackerRefused: t("locationRecording.status.trackerRefused")
        case .needsHttps: t("locationRecording.status.needsHttps")
        case .savingBattery: t("locationRecording.status.savingBattery")
        case .paused(let until):
            until.map { t("locationRecording.pausedUntil", ["time": $0.formatted(date: .omitted, time: .shortened)]) }
                ?? t("locationRecording.pausedIndefinitely")
        case .saved(let date):
            t("locationRecording.status.lastSaved", ["time": date.formatted(Date.RelativeFormatStyle(presentation: .named, unitsStyle: .wide))])
        case .recording: t("locationRecording.status.recording")
        }
    }

    private var statusIsProblem: Bool {
        switch store.status {
        case .needsAlways, .needsPrecise, .trackerRefused, .needsHttps: true
        default: false
        }
    }

    private var needsSettings: Bool {
        store.status == .needsAlways || store.status == .needsPrecise
    }

    /// 20e: what holds background location right now, recording and sharing.
    private var usedBy: String? {
        var uses: [String] = []
        if store.settings.enabled { uses.append(t("backgroundLocation.uses.recording")) }
        if sharing.activeCount > 0 { uses.append(t("backgroundLocation.uses.sharing", count: sharing.activeCount)) }
        guard !uses.isEmpty else { return nil }
        return t("backgroundLocation.usedBy", ["uses": uses.formatted(.list(type: .and))])
    }

    private var backgroundState: LocalizedStringKey {
        switch BackgroundLocationPermission.shared.authorization {
        case .always: "backgroundLocation.state.always"
        case .whenInUse: "backgroundLocation.state.whileUsing"
        default: "backgroundLocation.state.off"
        }
    }

    /// 09:00 tomorrow, as 20e's "tomorrow".
    private static var tomorrowMorning: Date {
        let calendar = Calendar.current
        let tomorrow = calendar.date(byAdding: .day, value: 1, to: calendar.startOfDay(for: .now)) ?? .now
        return calendar.date(bySettingHour: 9, minute: 0, second: 0, of: tomorrow) ?? tomorrow
    }
}
