import ParchmentKit
import SwiftUI

/// Guidance's bottom sheet (`GuidanceSheet.vue`, `GuidanceMenu.vue`): the summary or arrival panel in its peek, and
/// pulled up, the options: Steps, Map view, Map faces and Sound.
struct GuidanceSheet: View {
    @Environment(MapStore.self) private var map
    let store: GuidanceStore
    let camera: GuidanceCamera
    @Bindable var panels: GuidancePanels
    let hasNextLeg: Bool
    let onContinue: () -> Void
    let onEnd: () -> Void

    @Bindable private var settings = GuidanceSettingsStore.shared
    private let parking = ParkingStore.shared

    var body: some View {
        NavigationStack(path: $panels.path) {
            List {
                Section {
                    Group {
                        if store.status == .arrived {
                            ArrivalPanel(store: store, hasNextLeg: hasNextLeg, onContinue: onContinue, onDone: onEnd)
                        } else if store.roam != nil {
                            FreeRoamSummary(store: store, onWhereTo: { panels.open(.destination) }, onEnd: onEnd)
                        } else {
                            GuidanceSummary(store: store, onEnd: onEnd)
                        }
                    }
                    .onGeometryChange(for: CGFloat.self) { $0.size.height } action: { panels.fitPeek(summaryHeight: $0) }
                    .listRowInsets(EdgeInsets(top: 4, leading: 20, bottom: 12, trailing: 20))
                    .listRowBackground(Color.clear)
                }
                if !panels.isPeeking { options }
            }
            .listSectionSpacing(.compact)
            .contentMargins(.top, 8, for: .scrollContent)
            .scrollContentBackground(.hidden)
            .navigationTitle("guidance.menu.title")
            .toolbarVisibility(.hidden, for: .navigationBar)
            .navigationDestination(for: GuidancePanels.Panel.self) { panel in
                Group {
                    switch panel {
                    case .routes: GuidanceRoutes(alternatives: AlternativeRoutesStore.shared, onDone: panels.close)
                    case .search: AheadSearch(store: store, onFound: frameResults, onDone: panels.close).onDisappear { camera.resume() }
                    case .parking: ParkingPanel(parking: parking, onFound: frameResults, onDone: panels.close).onDisappear { camera.resume() }
                    case .destination: DestinationSearch(store: store, onDone: panels.close)
                    case .docks: DockPanel(docks: DockWatchStore.shared, onFound: frameResults, onDone: panels.close).onDisappear { camera.resume() }
                    default: GuidanceSteps(store: store)
                    }
                }
                .clearsPushedBackground()
            }
            .animation(.smooth, value: panels.detent)
        }
        .surface(.glass)
        .presentationDetents([.height(panels.peek), .medium], selection: $panels.detent)
        #if DEBUG
        .task {
            try? await Task.sleep(for: .seconds(4))
            for part in (LaunchOptions.expand ?? "").split(separator: ",") {
                if part == "menu" { panels.detent = .medium }
                if let panel = GuidancePanels.Panel(rawValue: String(part)) { panels.open(panel) }
            }
        }
        #endif
        .presentationBackgroundInteraction(.enabled)
        .presentationContentInteraction(.resizes)
        .interactiveDismissDisabled()
    }

    @ViewBuilder
    private var options: some View {
                if let roam = store.roam {
                    Section {
                        NavigationLink(value: GuidancePanels.Panel.destination) {
                            Label("guidance.menu.destination", systemImage: "mappin.and.ellipse")
                        }
                        NavigationLink(value: GuidancePanels.Panel.search) {
                            Label("guidance.menu.alongTheWay", systemImage: "magnifyingglass")
                        }
                        Picker(selection: Binding(get: { roam.mode }, set: { store.setFreeMode($0) })) {
                            ForEach(FreeMode.allCases, id: \.self) { Text(t("guidance.free.start.\($0.rawValue)")).tag($0) }
                        } label: {
                            Label("guidance.free.mode", systemImage: roam.mode.symbol)
                        }
                        .pickerStyle(.menu)
                    }
                } else {
                if let session = store.session, session.passedSegments.count + session.segments.count > 1 {
                    Section {
                        LiveTripTimeline(store: store, session: session)
                            .listRowInsets(EdgeInsets(top: 12, leading: 16, bottom: 12, trailing: 16))
                    }
                }
                Section {
                    if canReroute {
                        NavigationLink(value: GuidancePanels.Panel.search) {
                            Label("guidance.menu.searchAlongRoute", systemImage: "magnifyingglass")
                        }
                        NavigationLink(value: GuidancePanels.Panel.routes) {
                            Label("guidance.menu.routes", systemImage: "arrow.triangle.branch")
                        }
                    }
                    if parking.isOffered {
                        NavigationLink(value: GuidancePanels.Panel.parking) {
                            Label("guidance.menu.parking", systemImage: parking.destination?.vehicle == .bike ? "bicycle" : "parkingsign")
                        }
                    }
                    if DockWatchStore.shared.watched != nil {
                        NavigationLink(value: GuidancePanels.Panel.docks) {
                            Label("guidance.menu.docks", systemImage: "bicycle")
                        }
                    }
                    NavigationLink(value: GuidancePanels.Panel.steps) {
                        Label("guidance.menu.steps", systemImage: "list.bullet")
                    }
                }
                }
                Section {
                    Picker(selection: Binding(get: { camera.mode }, set: {
                        camera.mode = $0
                        settings.guidance.cameraMode = $0
                    })) {
                        ForEach(CameraMode.cycle, id: \.self) { Text(t("guidance.camera.modes.\($0.rawValue)")).tag($0) }
                    } label: {
                        Label("guidance.settings.cameraMode", systemImage: "view.3d")
                    }
                    Picker(selection: $settings.guidance.bearingMode) {
                        ForEach([BearingMode.lookAhead, .straight], id: \.self) {
                            Text(t("guidance.camera.bearing.\($0.rawValue)")).tag($0)
                        }
                    } label: {
                        Label("guidance.settings.bearingMode", systemImage: "safari")
                    }
                    if let mode = store.travelMode {
                        Picker(selection: Binding(get: { settings.soundMode(mode) }, set: { settings.guidance.setSoundMode($0, for: mode) })) {
                            ForEach(SoundMode.allCases, id: \.self) { Text(t("guidance.sound.\($0.rawValue)")).tag($0) }
                        } label: {
                            Label("guidance.sound.title", systemImage: "speaker.wave.2")
                        }
                        if ModeProfile.of(mode).speedometer {
                            Picker(selection: $settings.guidance.speedDisplay) {
                                ForEach(SpeedDisplay.allCases, id: \.self) { Text(t("guidance.speed.displaysShort.\($0.rawValue)")).tag($0) }
                            } label: {
                                Label("guidance.settings.speedDisplay", systemImage: "gauge.with.needle")
                            }
                        }
                    }
                }
                .pickerStyle(.menu)
    }

    /// Frames what a panel found and the traveller, until the panel closes.
    private func frameResults() {
        guard let bounds = GuidanceResultsStore.shared.bounds(around: store.puck?.position) else { return }
        camera.release()
        let screen = UIScreen.main.bounds.size
        // Beside the dash's column the whole height is clear; under the phone's banner and open sheet only a band is.
        let leading = map.guidanceLeadingInset
        let top = leading > 0 ? 60.0 : 250.0, bottom = leading > 0 ? 60.0 : screen.height * 0.55
        map.engine?.setGuidanceCamera(PreviewCamera.fitting(bounds, width: screen.width - leading, height: screen.height - top - bottom, top: top),
                                                  bottomInset: bottom, duration: 0.6)
    }

    private var canReroute: Bool {
        guard store.roam == nil else { return false }
        guard let session = store.session else { return false }
        return Reroute.canReroute(store.puck.flatMap { session.route.segment(at: $0.s)?.mode } ?? session.mode)
    }

}

/// The upcoming steps (`GuidanceSteps.vue`): each turn's arrow, words and how far it is.
struct GuidanceSteps: View {
    let store: GuidanceStore

    private let app = AppStore.shared

    var body: some View {
        List {
            if let session = store.session {
                let s = store.puck?.s ?? 0
                ForEach(session.route.steps.filter { $0.startDistance > s }, id: \.index) { step in
                    HStack(spacing: 12) {
                        ManeuverIconView(step: step, on: session.route, size: 28)
                            .foregroundStyle(.primary)
                        Text(verbatim: InstructionText.listedStepText(session.route, step, rich: session.richGuidance)).lineLimit(2)
                        Spacer(minLength: 8)
                        Text(verbatim: DistanceFormat.format(meters: step.startDistance - s, units: app.unitSystem))
                            .font(.subheadline).foregroundStyle(.secondary).monospacedDigit()
                    }
                    .frame(minHeight: 44)
                }
            }
        }
        .navigationTitle("guidance.menu.steps")
        .navigationBarTitleDisplayMode(.inline)
    }
}
