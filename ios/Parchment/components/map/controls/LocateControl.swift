import ParchmentKit
import SwiftUI

struct LocateControl: View {
    private let map = MapStore.shared

    var body: some View {
        MapControlButton(
            label: t("map.controls.locate"),
            systemImage: map.isFollowingUser ? "location.fill" : "location",
            inputLabels: [String(localized: "settings.mapSettings.controls.locate")]
        ) {
            map.locate()
        }
    }
}
