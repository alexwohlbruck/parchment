import ParchmentKit
import SwiftUI

/// The full-screen map (31i): drag, Crown and double-tap, Recentre in the corner, the selected pin's name at the bottom.
struct WatchMapView: View {
    let target: WatchMapTarget
    @State private var model: MapCameraModel
    @State private var selected: String?
    @State private var tiles = MapTileStore.shared
    @State private var location = MapLocationService.shared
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
            .toolbar {
                ToolbarItem(placement: .topBarTrailing) {
                    Button {
                        if let fix = location.fix { model.recentre(on: fix.coordinates, reduceMotion: reduceMotion) }
                    } label: {
                        Image(systemName: model.following ? "location.fill" : "location")
                    }
                    .accessibilityLabel(t("map.controls.locate"))
                    .disabled(location.fix == nil)
                }
                if let pin = target.overlays.pins.first(where: { $0.id == selected }) {
                    ToolbarItem(placement: .bottomBar) {
                        NavigationLink(value: WatchPage.route(WatchDestination(name: pin.name, coordinates: pin.coordinates), subtitle: nil)) {
                            Text(verbatim: pin.name)
                                .lineLimit(1)
                        }
                        .buttonStyle(.glass)
                    }
                }
            }
    }

    @ViewBuilder
    private var credit: some View {
        if let attribution = tiles.attribution, selected == nil {
            Text(verbatim: attribution)
                .font(.caption2)
                .foregroundStyle(.secondary)
                .lineLimit(1)
                .accessibilityHidden(true)
        }
    }
}
