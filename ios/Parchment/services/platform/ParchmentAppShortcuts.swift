import AppIntents
import ParchmentKit

/// Phrases live in `AppShortcuts.xcstrings`, exported from `platform.shortcuts.phrase.*`.
struct ParchmentAppShortcuts: AppShortcutsProvider {
    static var appShortcuts: [AppShortcut] {
        AppShortcut(intent: GetDirectionsIntent(), phrases: [
            "Directions to \(\.$place) in \(.applicationName)",
            "Get directions to \(\.$place) with \(.applicationName)",
            "Navigate to \(\.$place) with \(.applicationName)",
        ], shortTitle: "platform.shortcuts.directions", systemImageName: "arrow.triangle.turn.up.right.diamond.fill")
        AppShortcut(intent: ShowDeparturesIntent(), phrases: [
            "Departures at \(\.$stop) in \(.applicationName)",
            "Next departures at \(\.$stop) in \(.applicationName)",
        ], shortTitle: "platform.widget.departures.title", systemImageName: "tram.fill")
        AppShortcut(intent: DirectionsHomeIntent(), phrases: [
            "Directions home with \(.applicationName)",
            "Take me home with \(.applicationName)",
            "Get home with \(.applicationName)",
        ], shortTitle: "platform.shortcuts.directionsHome", systemImageName: "house.fill")
    }
}
