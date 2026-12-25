import AppIntents
import ParchmentKit
import SwiftUI
import WidgetKit

@main
struct ParchmentWatchWidgets: WidgetBundle {
    var body: some Widget {
        LeaveByComplication()
        NearbyComplication()
        DirectionsHomeComplication()
        GuidanceComplication()
        DirectionsHomeControl()
    }
}

/// Directions home in Control Center and on the Action Button, opening the route to Home in the watch app.
struct DirectionsHomeControl: ControlWidget {
    var body: some ControlWidgetConfiguration {
        StaticControlConfiguration(kind: "app.parchment.watch.directionsHomeControl") {
            ControlWidgetButton(action: OpenURLIntent(WatchDeepLink.home.url)) {
                Label(t("platform.shortcuts.directionsHome"), systemImage: "house.fill")
            }
        }
        .displayName(LocalizedStringResource(stringLiteral: t("platform.shortcuts.directionsHome")))
    }
}
