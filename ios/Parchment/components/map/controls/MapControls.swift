import ParchmentKit
import SwiftUI

/// The floating controls over the map, in the web's mobile corners, or its desktop ones on the wide layout.
struct MapControls: View {
    @Environment(MapToolsStore.self) private var mapTools
    @Environment(\.layoutMode) private var layout
    @Environment(\.isNarrowWindow) private var narrow
    private let settings = MapSettingsStore.shared
    /// Between the lowest control and the sheet under it.
    private static let sheetGap: CGFloat = 12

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
        VStack(alignment: column == nil ? .trailing : .center, spacing: 8) {
            if settings.showsZoomControl(layout, narrow: narrow) { ZoomControl() }
            CompassControl()
            FloorControl().layoutPriority(1)
            Spacer(minLength: 0)
            StreetViewControl()
            LayerControl()
            LocateControl()
        }
        .frame(width: column?.width)
        .padding(.top, column.map { $0.top + 8 } ?? 0)
        .frame(maxWidth: .infinity, alignment: .trailing)
        .overlay(alignment: .topLeading) { topLeading }
        .padding(.leading, 16 + map.sideInsets.leading)
        .padding(.trailing, trailingPadding)
        .padding(.top, map.topInset + (column == nil ? 12 : 0))
        .padding(.bottom, (layout == .tabletop ? map.floatingBottomCover : 0) + (column?.bottom ?? 0) + FloatingSheetMetrics.margin)
    }

    /// Maps on Mac: the rest of the controls, weather among them, are in the window's toolbar (`MacMapToolbar`). The
    /// battery saver at the top leading corner beside the sidebar and any open page, map info under it at the bottom;
    /// sync and the compass trailing.
    private var mac: some View {
        ZStack {
            VStack(alignment: .trailing, spacing: 10) {
                SyncStatusChip(height: MapControlMetrics.size)
                CompassControl()
                FloorControl().layoutPriority(1)
            }
            .frame(maxWidth: .infinity, maxHeight: .infinity, alignment: .topTrailing)
            VStack(alignment: .leading, spacing: 10) {
                BatterySaverControl()
                    .animation(.smooth, value: PowerStore.shared.saving)
                Spacer(minLength: 0)
                MapControlButton(label: t("map.controls.mapInfo"), systemImage: "info", size: 28) { AboutStore.shared.isOpen = true }
            }
            .frame(maxWidth: .infinity, maxHeight: .infinity, alignment: .leading)
            .padding(.leading, map.leadingCover)
            .animation(.smooth(duration: 0.25), value: map.leadingCover)
        }
        .padding(10)
        .padding(.top, MacSidebarMetrics.paneTop - 10)
        .refreshesWeather()
    }

    private var phone: some View {
        HStack(alignment: .top) {
            topLeading.padding(.top, map.topInset)
            Spacer()
            VStack(alignment: column == nil ? .trailing : .center) {
                if settings.showsZoomControl(layout, narrow: narrow) { ZoomControl() }
                CompassControl()
                FloorControl().layoutPriority(1)
                if drawsOnCanvas { stack }
                Spacer()
                if !drawsOnCanvas {
                    stack.onGeometryChange(for: CGFloat.self) { $0.size.height } action: { stackHeight = $0 }
                }
            }
            .frame(width: column?.width)
            .padding(.top, map.topInset + (column?.top ?? 0))
        }
        .padding(.leading, 16 + map.sideInsets.leading)
        .padding(.trailing, trailingPadding)
        .padding(.top, 8)
        .padding(.bottom, min(bottomInset, max(dashboardClearance, height - stackHeight - 64)))
        .animation(.smooth, value: drawsOnCanvas)
        .animation(.smooth, value: map.indoorFocus?.venue)
        .onGeometryChange(for: CGFloat.self) { $0.frame(in: .global).maxY } action: { safeBottom = $0 }
        .onGeometryChange(for: CGFloat.self) { $0.size.height } action: { height = $0 }
    }

    /// iPhone Duo's column beside its status region, which the trailing controls stand in.
    private var column: ControlColumn? { map.controlColumn }

    private var trailingPadding: CGFloat { column == nil ? 16 + map.sideInsets.trailing : 0 }

    private var stack: some View {
        VStack(spacing: 8) {
            StreetViewControl()
            LayerControl()
            LocateControl()
        }
    }

    /// The canvas tool bar takes the bottom of the map, so the controls move to the top corner, as Maps keeps them.
    private var drawsOnCanvas: Bool { CanvasMapStore.shared.toolbarHeight > 0 }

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
        let aboveSheet = cover - (map.screenHeight - safeBottom) + Self.sheetGap
        return max(dashboardClearance, aboveSheet)
    }

    /// Above the dashboard sheet where it actually sits, which grows with the search row's text size.
    private var dashboardClearance: CGFloat {
        guard let top = map.dashboardSheetTop else { return MobileNavigation.peekHeight }
        return max(MobileNavigation.peekHeight, top > 0 ? safeBottom - top + Self.sheetGap : 0)
    }
}
