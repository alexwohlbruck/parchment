import SwiftUI

struct LocateControl: View {
    private let map = MapStore.shared

    var body: some View {
        MapControlButton(
            label: "Show my location",
            systemImage: map.isFollowingUser ? "location.fill" : "location"
        ) {
            map.locate()
        }
    }
}
