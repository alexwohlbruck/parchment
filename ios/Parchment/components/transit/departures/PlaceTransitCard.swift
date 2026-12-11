import ParchmentKit
import SwiftUI

/// `PlaceTransitCard.vue`, as Maps lists a station's departures: "Departures" opening the tab, one row per line and
/// direction with its next three runs, then transfers and who provides the times.
struct PlaceTransitCard: View {
    let board: StopBoardModel
    let onOpenTab: () -> Void

    var body: some View {
        SwiftUI.TimelineView(.everyMinute) { context in
            let now = context.date
            let stop = board.board(now, limit: 3)
            VStack(alignment: .leading, spacing: PlacePanel.blockSpacing) {
                VStack(alignment: .leading, spacing: 8) {
                    SectionHeader(title: "place.transit.departures", action: onOpenTab)
                    PlaceSection {
                        if stop.groups.isEmpty {
                            Text("place.transit.noUpcomingDepartures")
                                .font(.subheadline)
                                .foregroundStyle(.secondary)
                                .frame(maxWidth: .infinity, minHeight: 44)
                        }
                        ForEach(stop.groups, id: \.routeKey) { group in
                            ForEach(group.directions, id: \.headsign) { direction in
                                DepartureRow(route: group.route, direction: direction, now: now, at: board.info.point, feedId: board.info.feedId,
                                             countdownStop: board.countdownStop)
                            }
                        }
                    }
                    if let agency = board.departures.first?.agency?.name?.nilIfEmpty {
                        Text(verbatim: t("place.transit.providedBy", ["agency": agency]))
                            .font(.footnote)
                            .foregroundStyle(.secondary)
                    }
                }
                StationTransfers(stations: stop.transferStations, routes: board.info.routes, now: now, at: board.info.point, feedId: board.info.feedId)
            }
        }
    }
}
