import SwiftUI

/// The floating controls over the map, in the web's mobile corners, or its desktop ones on the wide layout.
struct MapControls: View {
    @Environment(MapToolsStore.self) private var mapTools
    @Environment(\.layoutMode) private var layout
    @Environment(\.isNarrowWindow) private var narrow
    private let settings = MapSettingsStore.shared

    /// The safe area's bottom edge in screen points.
    @State private var safeBottom: CGFloat = 0
    @State private var height: CGFloat = 0
    @State private var stackHeight: CGFloat = 0

    @Environment(MapStore.self) private var map

    var body: some View {
        if AppPlatform.isMac { mac } else if layout.usesCard { wide } else { phone }
    }

    /// The web's desktop corners: zoom and compass at the top trailing corner, street view, layers and locate at the
    /// bottom trailing one. The card holds the bottom-leading corner.
    ///
    /// No `GlassEffectContainer`: these controls come and go, and iOS 26 traps (`SDFLayer.finishUpdatingStyle`) when
    /// glass joins a container beside glass that didn't change.
    private var wide: some View {
        VStack(alignment: .trailing, spacing: 8) {
            if settings.showsZoomControl(layout, narrow: narrow) { ZoomControl() }
            CompassControl()
            Spacer(minLength: 0)
            StreetViewControl()
            LayerControl()
            LocateControl()
        }
        .frame(maxWidth: .infinity, alignment: .trailing)
        .overlay(alignment: .topLeading) { topLeading }
        .padding(.horizontal, 16)
        .padding(.top, map.topInset + 12)
        .padding(.bottom, map.bottomInset + FloatingSheetMetrics.margin)
    }

    /// Maps on Mac: your account, map modes, location, zoom and the compass down the top trailing edge; street view at
    /// the bottom, beside the sidebar and the panel.
    private var mac: some View {
        VStack(alignment: .trailing, spacing: 8) {
            HStack(spacing: 8) {
                SyncStatusChip(height: 32)
                AccountMenu(size: 32)
            }
            LayerControl()
            LocateControl()
            if settings.showsZoomControl(layout, narrow: narrow) { ZoomControl() }
            CompassControl()
            Spacer(minLength: 0)
            topLeading
        }
        .frame(maxWidth: .infinity, alignment: .trailing)
        .overlay(alignment: .bottomLeading) {
            StreetViewControl().padding(.leading, map.floatingCardTrailing)
        }
        .padding(12)
    }

    private var phone: some View {
        HStack(alignment: .top) {
            // The clock holds the status bar's leading side, so this corner starts under it.
            topLeading.padding(.top, map.topInset)
            Spacer()
            VStack(alignment: .trailing) {
                if settings.showsZoomControl(layout, narrow: narrow) { ZoomControl() }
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
        .padding(.horizontal, 16)
        .padding(.top, 8)
        .padding(.bottom, min(bottomInset, max(dashboardClearance, height - stackHeight - 64)))
        .onGeometryChange(for: CGFloat.self) { $0.frame(in: .global).maxY } action: { safeBottom = $0 }
        .onGeometryChange(for: CGFloat.self) { $0.size.height } action: { height = $0 }
    }

    /// `Map.vue`'s top-left corner: weather, then the battery saver.
    private var topLeading: some View {
        VStack(alignment: .leading, spacing: 0) {
            WeatherControl()
            BatterySaverControl()
        }
        .animation(.smooth, value: PowerStore.shared.saving)
        .refreshesWeather()
    }

    /// Clears the dashboard's peek, or rides just above the content sheet or the map tool's sheet.
    private var bottomInset: CGFloat {
        let cover = max(map.contentSheetCover, mapTools.sheetTop.map { map.screenHeight - $0 } ?? 0)
        let aboveSheet = cover + CanvasMapStore.shared.toolbarHeight - (map.screenHeight - safeBottom) + 8
        return max(dashboardClearance, aboveSheet)
    }

    /// Above the dashboard sheet where it actually sits, which grows with the search row's text size.
    private var dashboardClearance: CGFloat {
        guard let top = map.dashboardSheetTop else { return MobileNavigation.peekHeight }
        return max(MobileNavigation.peekHeight, top > 0 ? safeBottom - top + 8 : 0)
    }
}
