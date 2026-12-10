import SwiftUI

/// The floating controls over the map, in the web's mobile corners, or its desktop ones on the wide layout.
struct MapControls: View {
    @Environment(\.layoutMode) private var layout
    private let settings = MapSettingsStore.shared

    /// The safe area's bottom edge in screen points.
    @State private var safeBottom: CGFloat = 0
    @State private var height: CGFloat = 0
    @State private var stackHeight: CGFloat = 0

    private let map = MapStore.shared

    var body: some View {
        if layout == .wide { wide } else { phone }
    }

    /// One column at the top trailing corner, as Maps on iPad: the card at the bottom leading corner never covers it.
    private var wide: some View {
        GlassEffectContainer {
            VStack(alignment: .trailing, spacing: 8) {
                LayerControl()
                LocateControl()
                StreetViewControl()
                if settings.showsZoomControl(layout) { ZoomControl() }
                CompassControl()
                Spacer()
            }
            .frame(maxWidth: .infinity, alignment: .trailing)
        }
        .padding(.horizontal, 16)
        .padding(.top, map.topInset + 12)
        .padding(.bottom, map.bottomInset + 12)
    }

    private var phone: some View {
        GlassEffectContainer {
            HStack(alignment: .top) {
                // Top left: weather and the battery saver will sit here.
                HStack {}
                Spacer()
                VStack(alignment: .trailing) {
                    if settings.showsZoomControl(layout) { ZoomControl() }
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
        .padding(.bottom, min(bottomInset, max(dashboardClearance, height - stackHeight - 64)))
        .onGeometryChange(for: CGFloat.self) { $0.frame(in: .global).maxY } action: { safeBottom = $0 }
        .onGeometryChange(for: CGFloat.self) { $0.size.height } action: { height = $0 }
    }

    /// Clears the dashboard's peek, or rides just above the content sheet or the map tool's sheet.
    private var bottomInset: CGFloat {
        let cover = max(map.contentSheetCover, MapToolsStore.shared.sheetTop.map { map.screenHeight - $0 } ?? 0)
        let aboveSheet = cover + CanvasMapStore.shared.toolbarHeight - (map.screenHeight - safeBottom) + 8
        return max(dashboardClearance, aboveSheet)
    }

    /// Above the dashboard sheet where it actually sits, which grows with the search row's text size.
    private var dashboardClearance: CGFloat {
        guard let top = map.dashboardSheetTop else { return MobileNavigation.peekHeight }
        return max(MobileNavigation.peekHeight, top > 0 ? safeBottom - top + 8 : 0)
    }
}
