import ParchmentKit
import SwiftUI

/// The full-screen map (31i): drag, Crown and double-tap, Recentre in the corner, *Save this area* (31l), the map's
/// options and touch and hold to mark where you stand (31n), and the selected pin's name or your height at the bottom.
struct WatchMapView: View {
    let target: WatchMapTarget
    @State private var model: MapCameraModel
    @State private var selected: String?
    @State private var tiles = MapTileStore.shared
    @State private var location = MapLocationService.shared
    @State private var offline = OfflineAreasStore.shared
    @State private var saving = false
    @State private var showingOptions = false
    @State private var outdoors = OutdoorsStore.shared
    @State private var marked = MarkedLocationsStore.shared
    @State private var backtrack = BacktrackStore.shared
    @State private var contexts = WatchContextStore.shared
    @Environment(\.accessibilityReduceMotion) private var reduceMotion

    init(target: WatchMapTarget) {
        self.target = target
        _model = State(initialValue: target.model(in: WatchMapTarget.screen))
        _selected = State(initialValue: target.selected)
    }

    var body: some View {
        MapCanvasView(model: model, overlays: overlays, selected: $selected, onLongPress: markHere)
            .ignoresSafeArea()
            .overlay(alignment: .bottom) { credit }
            .overlay(alignment: .top) { notSaved }
            .toolbar {
                ToolbarItem(placement: .topBarTrailing) {
                    Button {
                        if let fix = location.fix { model.recentre(on: fix.coordinates, reduceMotion: reduceMotion) }
                    } label: {
                        Image(systemName: model.following ? "location.fill" : "location")
                    }
                    .accessibilityLabel(t("map.controls.locate"))
                    .disabled(location.fix == nil)
                    .handGestureShortcut(.primaryAction)
                }
                ToolbarItemGroup(placement: .bottomBar) {
                    saveArea
                    Button {
                        showingOptions = true
                    } label: {
                        Image(systemName: "map")
                    }
                    .accessibilityLabel(t("watch.map.options"))
                    Spacer()
                    if let pin = overlays.pins.first(where: { $0.id == selected }) {
                        NavigationLink(value: page(for: pin)) {
                            Text(verbatim: pin.name)
                                .lineLimit(1)
                        }
                        .buttonStyle(.glass)
                    } else if outdoors.style == .outdoors, let elevation = outdoors.elevation {
                        Text(t("watch.map.elevation", ["value": DistanceFormat.elevation(elevation, metric: !imperial)]))
                            .font(.caption2)
                            .lineLimit(1)
                            .minimumScaleFactor(0.8)
                    }
                }
            }
            .sheet(isPresented: $showingOptions) {
                NavigationStack { MapOptionsView() }
            }
            .onAppear(perform: outdoors.startElevation)
            #if DEBUG
            .task { await LaunchFixture.drive(map: self.markHere, options: { showingOptions = true }) }
            #endif
            .onDisappear(perform: outdoors.stopElevation)
            .onChange(of: imperial) { MapTileStore.shared.styleChanged() }
    }

    private var overlays: MapOverlays {
        var overlays = target.overlays
        overlays.pins += marked.locations.map(MapPin.marked)
        overlays.trail = backtrack.line
        return overlays
    }

    private var imperial: Bool { contexts.context?.settings.units == .imperial }

    private func page(for pin: MapPin) -> WatchPage {
        if let id = pin.markedId { return .marked(id) }
        if pin.isFriend { return .route(WatchDestination(name: pin.name, coordinates: pin.coordinates), subtitle: nil) }
        return .place(pin.place)
    }

    /// Touch and hold marks where you stand, not where the finger is, as Apple's *Mark Location* does.
    private func markHere() {
        if let location = marked.markHere() { selected = MapPin.marked(location).id }
    }

    /// Keeps the screen plus 2 km for use with no connection; a check once the screen is inside a saved area.
    private var saveArea: some View {
        let saved = offline.area(enclosing: OfflinePacks.saveAreaBounds(model.camera, viewport: model.viewport, margin: 0)) != nil
        return Button {
            save()
        } label: {
            if saving {
                ProgressView()
            } else {
                Image(systemName: saved ? "checkmark.circle.fill" : "arrow.down.circle")
            }
        }
        .accessibilityLabel(saved ? t("watch.offline.saved") : t("watch.offline.saveArea"))
        .disabled(saved || saving || model.viewport.width == 0)
    }

    /// With no connection, names the middle of the screen when nothing saved can draw it.
    @ViewBuilder
    private var notSaved: some View {
        let _ = tiles.revision
        if tiles.isOffline, model.viewport.width > 0, !tiles.canDrawCentre(model.camera, viewport: model.viewport) {
            Text(t("watch.map.offlineArea"))
                .font(.caption2)
                .foregroundStyle(.secondary)
        }
    }

    private func save() {
        let bounds = OfflinePacks.saveAreaBounds(model.camera, viewport: model.viewport)
        let centre = model.camera.center
        saving = true
        Task {
            let name = await OfflineAreaNamer.name(at: centre, api: WatchSessionStore.shared.api, taken: offline.areas.map(\.name))
            offline.add(OfflineArea(id: UUID().uuidString, name: name, bounds: bounds, source: .watch))
            saving = false
        }
    }

    @ViewBuilder
    private var credit: some View {
        if let attribution = tiles.attribution, selected == nil {
            Text(verbatim: attribution)
                .font(.system(size: 9))
                .foregroundStyle(.secondary)
                .lineLimit(1)
                .minimumScaleFactor(0.7)
                .padding(.horizontal, 32)
                .padding(.bottom, 4)
                .ignoresSafeArea()
                .accessibilityHidden(true)
        }
    }
}
