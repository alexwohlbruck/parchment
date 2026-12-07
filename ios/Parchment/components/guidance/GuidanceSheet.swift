import SwiftUI

/// Guidance's bottom sheet (`GuidanceSheet.vue`, `GuidanceMenu.vue`): the summary or arrival panel in its peek, and
/// pulled up, the options: Steps, Map view, Map faces and Sound.
struct GuidanceSheet: View {
    let store: GuidanceStore
    let camera: GuidanceCamera
    let onEnd: () -> Void

    @Bindable private var settings = GuidanceSettingsStore.shared
    @State private var detent = PresentationDetent.height(GuidanceSheet.peek)
    @State private var path: [String] = []

    var body: some View {
        NavigationStack(path: $path) {
            List {
                Section {
                    Group {
                        if store.status == .arrived {
                            ArrivalPanel(store: store, onDone: onEnd)
                        } else {
                            GuidanceSummary(store: store, onEnd: onEnd)
                        }
                    }
                    .listRowInsets(EdgeInsets(top: 4, leading: 20, bottom: 12, trailing: 20))
                    .listRowBackground(Color.clear)
                }
                if detent != .height(GuidanceSheet.peek) { options }
            }
            .listSectionSpacing(.compact)
            .contentMargins(.top, 8, for: .scrollContent)
            .scrollContentBackground(.hidden)
            .navigationTitle("guidance.menu.title")
            .toolbarVisibility(.hidden, for: .navigationBar)
            .navigationDestination(for: String.self) { panel in
                switch panel {
                case "routes": GuidanceRoutes(alternatives: AlternativeRoutesStore.shared, onDone: closePanel)
                case "search": AheadSearch(store: store, onFound: frameResults, onDone: closePanel).onDisappear { camera.resume() }
                default: GuidanceSteps(store: store)
                }
            }
            .animation(.smooth, value: detent)
        }
        .presentationDetents([.height(GuidanceSheet.peek), .medium], selection: $detent)
        #if DEBUG
        .task {
            let parts = (LaunchOptions.expand ?? "").split(separator: ",")
            try? await Task.sleep(for: .seconds(4))
            if parts.contains("menu") || parts.contains("steps") || parts.contains("routes") || parts.contains("search") { detent = .medium }
            if parts.contains("steps") { path = ["steps"] }
            if parts.contains("routes") { path = ["routes"] }
            if parts.contains("search") { path = ["search"] }
        }
        #endif
        .presentationBackgroundInteraction(.enabled)
        .presentationContentInteraction(.resizes)
        .interactiveDismissDisabled()
    }

    @ViewBuilder
    private var options: some View {
                Section {
                    if canReroute {
                        NavigationLink(value: "search") {
                            Label("guidance.menu.searchAlongRoute", systemImage: "magnifyingglass")
                        }
                        NavigationLink(value: "routes") {
                            Label("guidance.menu.routes", systemImage: "arrow.triangle.branch")
                        }
                    }
                    NavigationLink(value: "steps") {
                        Label("guidance.menu.steps", systemImage: "list.bullet")
                    }
                }
                Section {
                    Picker(selection: Binding(get: { camera.mode }, set: {
                        camera.mode = $0
                        settings.guidance.cameraMode = $0
                    })) {
                        ForEach(CameraMode.cycle, id: \.self) { Text(LocalizedStringKey(String("guidance.camera.modes.\($0.rawValue)"))).tag($0) }
                    } label: {
                        Label("guidance.settings.cameraMode", systemImage: "view.3d")
                    }
                    Picker(selection: $settings.guidance.bearingMode) {
                        ForEach([BearingMode.lookAhead, .straight], id: \.self) {
                            Text(LocalizedStringKey(String("guidance.camera.bearing.\($0.rawValue)"))).tag($0)
                        }
                    } label: {
                        Label("guidance.settings.bearingMode", systemImage: "safari")
                    }
                    if let mode = store.session?.mode {
                        Picker(selection: Binding(get: { settings.soundMode(mode) }, set: { settings.guidance.setSoundMode($0, for: mode) })) {
                            ForEach(SoundMode.allCases, id: \.self) { Text(LocalizedStringKey(String("guidance.sound.\($0.rawValue)"))).tag($0) }
                        } label: {
                            Label("guidance.sound.title", systemImage: "speaker.wave.2")
                        }
                    }
                }
                .pickerStyle(.menu)
    }

    private func closePanel() {
        path = []
        detent = .height(GuidanceSheet.peek)
    }

    /// Frames what a panel found and the traveller, until the panel closes.
    private func frameResults() {
        guard let bounds = GuidanceResultsStore.shared.bounds(around: store.puck?.position) else { return }
        camera.release()
        let screen = UIScreen.main.bounds.size
        let top = 250.0, bottom = screen.height * 0.55
        MapStore.shared.engine?.setGuidanceCamera(PreviewCamera.fitting(bounds, width: screen.width, height: screen.height - top - bottom, top: top),
                                                  bottomInset: bottom, duration: 0.6)
    }

    private var canReroute: Bool {
        guard let session = store.session else { return false }
        return Reroute.canReroute(store.puck.flatMap { session.route.segment(at: $0.s)?.mode } ?? session.mode)
    }

    static let peek: CGFloat = 120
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
                        ManeuverIconView(kind: step.instruction.kind, exit: step.instruction.exitNumber, size: 28)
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
