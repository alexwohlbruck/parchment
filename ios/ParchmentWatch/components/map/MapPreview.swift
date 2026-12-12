import ParchmentKit
import SwiftUI

/// The live map in a list row or a page (31i *Previews in lists*): it draws, the Crown keeps scrolling, a tap opens the
/// full map.
struct MapPreview: View {
    static let aspectRatio = 16.0 / 10

    let target: WatchMapTarget
    @State private var model: MapCameraModel

    init(_ target: WatchMapTarget, size: CGSize) {
        self.target = target
        _model = State(initialValue: target.model(in: size))
    }

    var body: some View {
        NavigationLink(value: WatchPage.map(target)) {
            MapCanvasView(model: model, overlays: target.overlays, interactive: false)
        }
        .buttonStyle(.plain)
    }

    /// A row's map at 16:10 across the screen.
    static var rowSize: CGSize {
        let width = WatchMapTarget.screen.width
        return CGSize(width: width, height: width / aspectRatio)
    }
}
