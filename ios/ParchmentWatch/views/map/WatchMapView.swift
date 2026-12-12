import ParchmentKit
import SwiftUI

/// The full-screen map (31i): drag, Crown and double-tap, Recentre in the corner, *Save this area* (31l) and the selected
/// pin's name at the bottom.
struct WatchMapView: View {
    let target: WatchMapTarget
    @State private var model: MapCameraModel
    @State private var selected: String?
    @State private var tiles = MapTileStore.shared
    @State private var location = MapLocationService.shared
    @State private var offline = OfflineAreasStore.shared
    @State private var saving = false
    @Environment(\.accessibilityReduceMotion) private var reduceMotion

    init(target: WatchMapTarget) {
        self.target = target
        _model = State(initialValue: target.model(in: WatchMapTarget.screen))
        _selected = State(initialValue: target.selected)
    }

    var body: some View {
        MapCanvasView(model: model, overlays: target.overlays, selected: $selected)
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
                    Spacer()
                    if let pin = target.overlays.pins.first(where: { $0.id == selected }) {
                        NavigationLink(value: pin.isFriend
                            ? WatchPage.route(WatchDestination(name: pin.name, coordinates: pin.coordinates), subtitle: nil)
                            : WatchPage.place(pin.place)) {
                            Text(verbatim: pin.name)
                                .lineLimit(1)
                        }
                        .buttonStyle(.glass)
                    }
                }
            }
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
