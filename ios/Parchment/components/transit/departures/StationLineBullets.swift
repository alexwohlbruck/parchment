import ParchmentKit
import SwiftUI

/// The station's lines under its name (`PlaceHeader.vue`), a line with no run on the board dimmed and saying so.
struct StationLineBullets: View {
    let lines: [StationLines.Line]
    var at: Coordinates?
    var feedId: String?

    var body: some View {
        FlowLayout(spacing: 4) {
            ForEach(lines, id: \.route.id) { line in
                let route = line.route
                TransitLineLink(feedId: feedId, routeId: route.id) {
                    StationRouteBullet(routeId: route.id, shortName: route.shortName, longName: route.longName, color: route.color,
                                       textColor: route.textColor, routeType: RouteType.Value(gtfs: route.type), at: at,
                                       title: title(line))
                        .opacity(line.inService ? 1 : 0.4)
                        .saturation(line.inService ? 1 : 0.5)
                }
            }
        }
        .animation(.smooth, value: lines.map(\.inService))
    }

    private func title(_ line: StationLines.Line) -> String {
        let name = line.route.longName?.nilIfEmpty ?? line.route.shortName?.nilIfEmpty
        guard !line.inService else { return name.map { t("place.transit.openRouteDetail", ["name": $0]) } ?? "" }
        return name.map { t("place.transit.notInServiceNamed", ["name": $0]) } ?? t("place.transit.notInService")
    }
}
