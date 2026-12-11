import SwiftUI

/// Set location while touch picks a vehicle's location, above the sheet.
struct VehiclePickPlacementButton: View {
    private let store = VehiclesStore.shared

    var body: some View {
        MapPlacementButton(shown: store.picking != nil && store.placementMode == .crosshair, title: "lookout.trackers.setLocation",
                           systemImage: "mappin") { store.pickAtCrosshair() }
    }
}
