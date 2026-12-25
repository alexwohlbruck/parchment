import ParchmentKit
import SwiftUI

struct LocateControl: View {
    @Environment(MapStore.self) private var map
    var grouped = false

    var body: some View {
        MapControlButton(
            label: t("map.controls.locate"),
            systemImage: map.isFollowingUser ? "location.fill" : "location",
            inputLabels: [String(localized: "settings.mapSettings.controls.locate")],
            grouped: grouped
        ) {
            map.locate()
        }
    }
}
