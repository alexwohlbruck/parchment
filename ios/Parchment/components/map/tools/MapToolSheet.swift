import ParchmentKit
import SwiftUI

/// The open map tool's sheet (`MeasureToolPanel.vue`): its title, the panel's own unit switch, Undo for Measure and
/// Close, over the panel. It sits over the content sheet with the map usable behind it.
struct MapToolSheet: View {
    @Environment(MapToolsStore.self) private var store
    @State private var height: CGFloat = 160
    @AccessibilityFocusState private var titleFocused: Bool

    var body: some View {
        @Bindable var store = store
        VStack(alignment: .leading, spacing: 14) {
            header(units: $store.units.system)
            switch store.activeTool {
            case .measure: MeasureToolView()
            case .radius: RadiusToolView()
            case .isochrone: IsochroneToolView()
            case .none: EmptyView()
            }
            MeasureExportActions()
        }
        .padding(.horizontal, 16)
        .padding(.top, 18)
        .padding(.bottom, 12)
        .frame(maxWidth: .infinity, alignment: .topLeading)
        .onGeometryChange(for: CGFloat.self) { $0.size.height } action: { height = $0 }
        .frame(maxHeight: .infinity, alignment: .top)
        .presentationDetents(store.activeTool == .isochrone ? [.height(height), .medium] : [.height(height)])
        .presentationBackgroundInteraction(.enabled)
        .presentationDragIndicator(.visible)
        .onGeometryChange(for: CGFloat.self) { $0.frame(in: .global).minY } action: { store.sheetTop = $0 }
        .onDisappear { store.sheetTop = nil }
        .onAppear { titleFocused = true }
        .droppedPinCard()
    }

    private func header(units: Binding<UnitSystem>) -> some View {
        HStack(spacing: 10) {
            HStack(spacing: 8) {
                Text(title).font(.headline).lineLimit(1)
                    .accessibilityAddTraits(.isHeader)
                    .accessibilityFocused($titleFocused)
                if store.activeTool == .isochrone, store.isochrone.status == .loading {
                    ProgressView().controlSize(.small)
                }
            }
            .layoutPriority(-1)
            Spacer(minLength: 0)
            Picker("measure.units", selection: units) {
                Text("measure.unitsMetricShort").tag(UnitSystem.metric).accessibilityLabel(Text("measure.unitsMetric"))
                Text("measure.unitsImperialShort").tag(UnitSystem.imperial).accessibilityLabel(Text("measure.unitsImperial"))
            }
            .pickerStyle(.segmented)
            .controlSize(.small)
            .fixedSize()
            if store.activeTool == .measure {
                Button { store.undo() } label: {
                    Image(systemName: "arrow.uturn.backward").scaledFont(15, weight: .medium, relativeTo: .subheadline, cap: .xxxLarge)
                }
                .buttonStyle(.glass)
                .buttonBorderShape(.circle)
                .disabled(!store.canUndo)
                .keyboardShortcut("z", modifiers: .command)
                .accessibilityLabel(Text("general.undo"))
                .background {
                    Button("general.redo") { store.redo() }
                        .keyboardShortcut("z", modifiers: [.command, .shift])
                        .hidden()
                }
            }
            Button(role: .close) { store.close() } label: {
                Image(systemName: "xmark").scaledFont(15, weight: .medium, relativeTo: .subheadline, cap: .xxxLarge)
            }
            .buttonStyle(.glass)
            .buttonBorderShape(.circle)
            .keyboardShortcut(.cancelAction)
            .accessibilityLabel(Text(closeLabel))
        }
        .frame(minHeight: 44)
    }

    private var title: LocalizedStringKey {
        switch store.activeTool {
        case .radius: "measure.circle"
        case .isochrone: "isochrone.title"
        default: "measure.title"
        }
    }

    private var closeLabel: LocalizedStringKey {
        switch store.activeTool {
        case .radius: "radius.close"
        case .isochrone: "isochrone.close"
        default: "measure.close"
        }
    }
}

extension View {
    /// The open map tool's sheet over whichever sheet is on top.
    func mapToolSheet(when presenting: Bool = true) -> some View {
        modifier(MapToolSheetPresenter(presenting: presenting))
    }
}

private struct MapToolSheetPresenter: ViewModifier {
    let presenting: Bool
    @Environment(MapToolsStore.self) private var store

    func body(content: Content) -> some View {
        content.sheet(isPresented: Binding(
            get: { presenting && store.activeTool != .none },
            set: { if !$0, store.activeTool != .none { store.close() } }
        )) {
            MapToolSheet()
        }
    }
}

/// The placing button at the bottom trailing corner of the map left above the tool's sheet (Google Maps' Add point).
struct MapToolPlacingButton: View {
    @Environment(MapToolsStore.self) private var store
    @Environment(MapStore.self) private var map

    var body: some View {
        content
            .animation(.smooth, value: store.isShown && store.placementMode == .crosshair && store.placing != nil)
        #if DEBUG
            .task { await launch() }
        #endif
    }

    @ViewBuilder
    private var content: some View {
        if store.isShown, store.placementMode == .crosshair, let placing = store.placing, let top = store.sheetTop {
            Button { store.placeAtCrosshair() } label: {
                Label(label(placing), systemImage: store.activeTool == .measure ? "plus" : "scope")
                    .font(.subheadline.weight(.semibold))
                    .padding(.horizontal, 4)
                    .frame(minHeight: 32)
            }
            .buttonStyle(.glassProminent)
            .buttonBorderShape(.capsule)
            .disabled(placing == .addPoint(enabled: false))
            .padding(.bottom, max(map.screenHeight - top, 0) + 12)
            .frame(maxWidth: .infinity, maxHeight: .infinity, alignment: .bottom)
            .transition(.opacity)
        }
    }

    #if DEBUG
    /// `--map-tool <measure|radius|isochrone> --points <lat,lng;…>` opens a tool and taps its points.
    private func launch() async {
        guard let tool = LaunchOptions.mapTool, !LaunchOptions.consumed("map-tool") else { return }
        try? await Task.sleep(for: .seconds(3))
        store.setActiveTool(tool, input: .touch)
        try? await Task.sleep(for: .seconds(1))
        for point in LaunchOptions.mapToolPoints { store.tap(at: point) }
    }
    #endif

    private func label(_ placing: MapToolsStore.Placing) -> LocalizedStringKey {
        switch placing {
        case .addPoint: "measure.addPoint"
        case .setCenter: "radius.setCenter"
        case .setRadius: "radius.setRadius"
        case .startHere: "library.routeBuilder.point.startHere"
        }
    }
}
