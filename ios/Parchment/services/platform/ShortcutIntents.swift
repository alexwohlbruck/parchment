import AppIntents
import Foundation
import ParchmentKit
import SwiftUI

/// The App Shortcuts' intents. They live in the app alone: an intent the widget extension also declares is looked up
/// there, where there's no shortcuts provider, and fails to run. Those that lead into the app route a `parchment://`
/// link in it, as `OpenURLIntent` refuses custom schemes.
struct GetDirectionsIntent: AppIntent {
    static let title: LocalizedStringResource = "platform.shortcuts.directions"
    static let openAppWhenRun = true

    @Parameter(title: "platform.widget.choosePlace")
    var place: PlaceEntity

    @Parameter(title: "directions.colorBy.mode")
    var mode: TravelModeEnum?

    init() {}

    init(place: PlaceEntity, mode: TravelModeEnum? = nil) {
        self.place = place
        self.mode = mode
    }

    @MainActor
    func perform() async throws -> some IntentResult {
        PlatformLinks.open(AppLinks.directions(to: .init(coordinates: place.coordinates, name: place.name, mode: mode?.rawValue)))
        return .result()
    }
}

/// Directions to Home, else the first frequent; the app's start when there's neither.
struct DirectionsHomeIntent: AppIntent {
    static let title: LocalizedStringResource = "platform.shortcuts.directionsHome"
    static let openAppWhenRun = true

    init() {}

    @MainActor
    func perform() async throws -> some IntentResult {
        PlatformLinks.open(AppLinks.directionsHome(PlatformSnapshotFile.read()))
        return .result()
    }
}

/// Opens a saved place; also what a Spotlight result for one runs.
struct OpenPlaceIntent: OpenIntent {
    static let title: LocalizedStringResource = "platform.shortcuts.openPlace"

    @Parameter(title: "platform.widget.choosePlace")
    var target: PlaceEntity

    init() {}

    @MainActor
    func perform() async throws -> some IntentResult {
        PlatformLinks.open(AppLinks.path(target.path))
        return .result()
    }
}

/// The next departures at a saved stop, answered in place without opening the app.
struct ShowDeparturesIntent: AppIntent {
    static let title: LocalizedStringResource = "platform.widget.departures.title"
    static let rows = 4

    @Parameter(title: "platform.widget.chooseStop")
    var stop: StopEntity

    init() {}

    @MainActor
    func perform() async throws -> some IntentResult & ShowsSnippetView {
        let now = Date.now
        var rows: [BoardRows.Row] = []
        if let api = SharedApi.client(), let board = try? await StopBoardService.board(stop.stop, api: api) {
            let index = await BulletIndexService.load(at: [stop.stop.coordinates], api: api, now: now)
            let point = board.point ?? stop.stop.coordinates
            rows = BoardRows.make(board.departures, now: now, unknownDirection: t("place.transit.unknownDirection"), limit: Self.rows) {
                index.bullet($0, at: point)
            }
        }
        return .result(view: DeparturesSnippet(stop: stop.stop.name, rows: rows, now: now))
    }
}

struct DeparturesSnippet: View {
    let stop: String
    let rows: [BoardRows.Row]
    let now: Date

    var body: some View {
        VStack(alignment: .leading, spacing: 8) {
            Text(verbatim: stop).font(.headline)
            if rows.isEmpty {
                Text(verbatim: t("platform.widget.noDepartures")).foregroundStyle(.secondary)
            }
            ForEach(rows) { BoardRowView(row: $0, now: now) }
        }
        .padding()
    }
}
