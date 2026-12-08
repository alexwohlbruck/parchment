import SwiftUI

/// The floating controls over the map, laid out like the web's mobile corners.
struct MapControls: View {
    /// The safe area's bottom edge in screen points.
    @State private var safeBottom: CGFloat = 0
    @State private var height: CGFloat = 0
    @State private var stackHeight: CGFloat = 0

    private let map = MapStore.shared

    var body: some View {
        GlassEffectContainer {
            HStack(alignment: .top) {
                // Top left: weather and the battery saver will sit here.
                HStack {}
                Spacer()
                VStack(alignment: .trailing) {
                    CompassControl()
                    Spacer()
                    VStack(spacing: 8) {
                        StreetViewControl()
                        LayerControl()
                        LocateControl()
                    }
                    .onGeometryChange(for: CGFloat.self) { $0.size.height } action: { stackHeight = $0 }
                }
            }
        }
        .padding(.horizontal, 16)
        .padding(.top, 8)
        .padding(.bottom, min(bottomInset, max(MobileNavigation.peekHeight, height - stackHeight - 64)))
        .onGeometryChange(for: CGFloat.self) { $0.frame(in: .global).maxY } action: { safeBottom = $0 }
        .onGeometryChange(for: CGFloat.self) { $0.size.height } action: { height = $0 }
    }

    /// Clears the dashboard's peek, or rides just above the content sheet or the map tool's sheet.
    private var bottomInset: CGFloat {
        let cover = max(map.contentSheetCover, MapToolsStore.shared.sheetTop.map { map.screenHeight - $0 } ?? 0)
        let aboveSheet = cover + CanvasMapStore.shared.toolbarHeight - (map.screenHeight - safeBottom) + 8
        return max(MobileNavigation.peekHeight, aboveSheet)
    }
}
