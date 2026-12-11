import SwiftUI

/// The canvas editor's Add point while touch places the armed tool's points, above the tool bar.
struct CanvasPlacementButton: View {
    private let canvases = CanvasMapStore.shared

    var body: some View {
        let drawing = canvases.editing?.drawing
        let action = drawing?.crosshairAction
        MapPlacementButton(shown: action != nil, title: title(action), systemImage: action == .startHere ? "scope" : "plus",
                           aboveSheet: canvases.toolbarHeight) { drawing?.placeAtCrosshair() }
    }

    private func title(_ action: AnnotationTools.CrosshairAction?) -> LocalizedStringKey {
        switch action {
        case .close: "library.routeBuilder.closeLoop"
        case .setCenter: "radius.setCenter"
        case .setRadius: "radius.setRadius"
        case .startHere: "library.routeBuilder.point.startHere"
        case .addPoint, nil: "measure.addPoint"
        }
    }
}
