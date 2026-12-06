import SwiftUI

struct MapView: View {
    var controlsVisible: Bool

    @Environment(\.colorScheme) private var colorScheme
    @Environment(\.scenePhase) private var scenePhase

    private let map = MapStore.shared
    private let settings = MapSettingsStore.shared
    private let servers = ServerStore.shared
    private let styles = BasemapStyleService.shared

    var body: some View {
        MapCanvas(basemap: basemap, terrain: terrain, objects: objects)
            .ignoresSafeArea()
            .overlay {
                MapControls()
                    .opacity(showsControls ? 1 : 0)
                    .allowsHitTesting(showsControls)
                    .animation(.smooth, value: showsControls)
            }
            .onGeometryChange(for: CGFloat.self) { $0.frame(in: .global).maxY } action: { bottom in
                map.screenHeight = bottom
            }
            .onChange(of: scenePhase, initial: true) { _, phase in
                if phase == .active { styles.refresh(for: basemap) }
            }
    }

    private var basemap: BasemapSelection {
        BasemapSelection(
            variant: settings.variant(colorScheme == .dark ? .dark : .light),
            server: servers.selected,
            projection: settings.projection
        )
    }

    private var terrain: Bool {
        #if DEBUG
        if LaunchOptions.terrain == "off" { return false }
        #endif
        return settings.terrain3d
    }

    private var objects: Bool {
        #if DEBUG
        if LaunchOptions.objects == "off" { return false }
        #endif
        return settings.objects3d
    }

    private var showsControls: Bool { controlsVisible && !map.isCoveredPastHalf }
}
