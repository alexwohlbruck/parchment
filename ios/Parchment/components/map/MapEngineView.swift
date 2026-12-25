import SwiftUI

/// What a map tells the view that holds it.
struct MapEngineNews {
    /// It has drawn all there is to see.
    var ready: () -> Void
    /// It cannot run on this device.
    var failed: () -> Void
}

/// Makes the map of an engine that is only in some builds. It draws the same values as `MapCanvas`, and makes itself
/// the store's engine once `isShown`.
protocol MapEngineFactory {
    func map(_ canvas: MapCanvas, isShown: Bool, news: MapEngineNews) -> AnyView
}

/// The experimental Ressel engine. Only a project generated from `ressel.yml` has it; see the README.
enum ResselEngine {
    static var factory: MapEngineFactory? {
        #if RESSEL
        ResselFactory()
        #else
        nil
        #endif
    }
}

/// The map, drawn by the chosen engine. On a change the old map stays until the new one has drawn.
struct MapEngineView: View {
    var canvas: MapCanvas

    private let engines = MapEngineStore.shared
    @State private var handover = MapEngineHandover()

    var body: some View {
        let wanted = engines.current
        ZStack {
            if handover.isMounted(.maplibre) || handover.shown == nil && wanted == .maplibre {
                mapLibre.zIndex(handover.shown == .ressel ? 0 : 1)
            }
            if handover.isMounted(.ressel), let factory = ResselEngine.factory {
                factory.map(canvas, isShown: handover.shown == .ressel,
                            news: MapEngineNews(ready: { handover.arrived(.ressel) }, failed: engines.resselFailed))
                    .zIndex(handover.shown == .ressel ? 1 : 0)
            }
        }
        .allowsHitTesting(handover.coming == nil)
        .onChange(of: wanted, initial: true) {
            if handover.shown != nil { canvas.scope.map.handOverCamera() }
            handover.want(wanted)
        }
        .onChange(of: engines.isOffered) { engines.offerChanged(from: $0, to: $1) }
        .task(id: handover.coming) {
            guard let coming = handover.coming else { return }
            try? await Task.sleep(for: MapEngineHandover.patience)
            if !Task.isCancelled { handover.arrived(coming) }
        }
    }

    private var mapLibre: MapCanvas {
        var canvas = canvas
        if handover.coming == .maplibre { canvas.onDrawn = { handover.arrived(.maplibre) } }
        return canvas
    }
}

extension MapCanvas {
    func drawnByChosenEngine() -> MapEngineView { MapEngineView(canvas: self) }
}
