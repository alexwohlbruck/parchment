import ParchmentKit
import SwiftUI

/// `StationTransfers.vue`: connecting stations with their own boards, transfer lines no board covers, and lines a walk
/// away with their distance.
struct StationTransfers: View {
    let stations: [StopBoard.TransferStation]
    let routes: [TransitStopInfo.StationRoute]
    let now: Date
    var at: Coordinates?
    var feedId: String?

    @Environment(Router.self) private var router

    var body: some View {
        let lines = StationLines.transfers(routes)
        let timed = Set(stations.flatMap { $0.groups.map(\.route.id) })
        let uncovered = lines.filter { $0.via == .transfer && !timed.contains($0.id) }
        let nearby = lines.filter { $0.via == .nearby }
        VStack(alignment: .leading, spacing: PlacePanel.blockSpacing) {
            if !stations.isEmpty || !uncovered.isEmpty {
                VStack(alignment: .leading, spacing: 8) {
                    SectionHeader(title: "place.transit.transfers")
                    ForEach(stations, id: \.name) { station in
                        VStack(alignment: .leading, spacing: 4) {
                            stationName(station)
                            PlaceSection {
                                ForEach(station.groups, id: \.routeKey) { group in
                                    ForEach(group.directions, id: \.headsign) { direction in
                                        DepartureRow(route: group.route, direction: direction, now: now, at: at, feedId: feedId, count: 2)
                                    }
                                }
                            }
                        }
                    }
                    if !uncovered.isEmpty {
                        PlaceSection { ForEach(uncovered, id: \.id) { lineRow($0) } }
                    }
                }
            }
            if !nearby.isEmpty {
                VStack(alignment: .leading, spacing: 8) {
                    SectionHeader(title: "place.transit.nearby")
                    PlaceSection { ForEach(nearby, id: \.id) { lineRow($0) } }
                }
            }
        }
    }

    @ViewBuilder
    private func stationName(_ station: StopBoard.TransferStation) -> some View {
        if let route = StopBoard.route(station) {
            SectionHeader(verbatim: station.name, size: .sm) { router.push(route) }
        } else {
            SectionHeader(verbatim: station.name, size: .sm)
        }
    }

    private func lineRow(_ line: TransitStopInfo.StationRoute) -> some View {
        TransitLineLink(feedId: feedId, routeId: line.id) {
            HStack(spacing: 12) {
                StationRouteBullet(routeId: line.id, shortName: line.shortName, longName: line.longName, color: line.color,
                                   textColor: line.textColor, routeType: RouteType.Value(gtfs: line.type), at: at, size: .md)
                    .frame(minWidth: 32)
                Text(verbatim: line.longName?.nilIfEmpty ?? line.shortName ?? "").font(.body).lineLimit(1)
                Spacer(minLength: 8)
                if let distance = line.distanceM {
                    Text(verbatim: DistanceFormat.format(meters: distance, units: AppStore.shared.unitSystem))
                        .font(.subheadline.monospacedDigit())
                        .foregroundStyle(.secondary)
                }
            }
            .frame(minHeight: 44)
            .contentShape(.rect)
            .accessibilityElement(children: .combine)
        }
    }
}
