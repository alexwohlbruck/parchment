import AppIntents
import ParchmentKit
import SwiftUI
import WidgetKit

struct DirectionsHomeControl: ControlWidget {
    var body: some ControlWidgetConfiguration {
        StaticControlConfiguration(kind: "directions-home-control") {
            ControlWidgetButton(action: DirectionsHomeControlIntent()) {
                Label("platform.shortcuts.directionsHome", systemImage: "house.fill")
            }
        }
        .displayName("platform.shortcuts.directionsHome")
    }
}

struct SearchControl: ControlWidget {
    var body: some ControlWidgetConfiguration {
        StaticControlConfiguration(kind: "search-control") {
            ControlWidgetButton(action: SearchControlIntent()) {
                Label("platform.shortcuts.search", systemImage: "magnifyingglass")
            }
        }
        .displayName("platform.shortcuts.search")
    }
}
