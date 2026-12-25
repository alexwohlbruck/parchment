import AppIntents
import ParchmentKit

/// *Directions home*, *Directions to {saved place}* and *Nearby departures* by Siri on the watch (31o).
struct WatchShortcuts: AppShortcutsProvider {
    static var appShortcuts: [AppShortcut] {
        AppShortcut(intent: WatchDirectionsHomeIntent(), phrases: [
            "Directions home with \(.applicationName)",
            "Take me home with \(.applicationName)",
            "Get home with \(.applicationName)",
        ], shortTitle: "platform.shortcuts.directionsHome", systemImageName: "house.fill")
        AppShortcut(intent: WatchDirectionsIntent(), phrases: [
            "Directions to \(\.$place) in \(.applicationName)",
            "Get directions to \(\.$place) with \(.applicationName)",
            "Navigate to \(\.$place) with \(.applicationName)",
        ], shortTitle: "platform.shortcuts.directions", systemImageName: "arrow.triangle.turn.up.right.diamond.fill")
        AppShortcut(intent: WatchNearbyIntent(), phrases: [
            "Nearby departures in \(.applicationName)",
            "What's leaving nearby in \(.applicationName)",
        ], shortTitle: "platform.widget.nearby.title", systemImageName: "tram.fill")
    }
}

struct WatchDirectionsHomeIntent: AppIntent {
    static let title: LocalizedStringResource = "platform.shortcuts.directionsHome"
    static let openAppWhenRun = true

    @MainActor
    func perform() async throws -> some IntentResult {
        WatchRouter.shared.open(.home)
        return .result()
    }
}

struct WatchNearbyIntent: AppIntent {
    static let title: LocalizedStringResource = "platform.widget.nearby.title"
    static let openAppWhenRun = true

    @MainActor
    func perform() async throws -> some IntentResult {
        WatchRouter.shared.open(.nearby)
        return .result()
    }
}

struct WatchDirectionsIntent: AppIntent {
    static let title: LocalizedStringResource = "platform.shortcuts.directions"
    static let openAppWhenRun = true

    @Parameter(title: "platform.widget.choosePlace")
    var place: WatchPlaceEntity

    @MainActor
    func perform() async throws -> some IntentResult {
        WatchRouter.shared.path = [.route(WatchDestination(name: place.name, coordinates: place.coordinates), subtitle: nil)]
        return .result()
    }
}

/// A frequent or saved place on the watch, for Siri.
struct WatchPlaceEntity: AppEntity {
    static let typeDisplayRepresentation: TypeDisplayRepresentation = "platform.widget.choosePlace"
    static let defaultQuery = WatchPlaceQuery()

    let id: String
    let name: String
    let coordinates: Coordinates

    init(_ place: WatchContext.Place) {
        id = place.id
        name = place.name
        coordinates = place.coordinates
    }

    var displayRepresentation: DisplayRepresentation {
        DisplayRepresentation(title: "\(name)")
    }
}

struct WatchPlaceQuery: EntityStringQuery {
    func entities(for identifiers: [String]) async throws -> [WatchPlaceEntity] {
        await places().filter { identifiers.contains($0.id) }
    }

    func entities(matching string: String) async throws -> [WatchPlaceEntity] {
        await places().filter { $0.name.localizedCaseInsensitiveContains(string) }
    }

    func suggestedEntities() async throws -> [WatchPlaceEntity] { await places() }

    @MainActor
    private func places() -> [WatchPlaceEntity] {
        guard let context = WatchContextStore.shared.context else { return [] }
        return (context.frequents + context.favourites).map(WatchPlaceEntity.init)
    }
}
