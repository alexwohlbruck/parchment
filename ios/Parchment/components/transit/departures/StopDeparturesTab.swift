import ParchmentKit
import SwiftUI

/// `StopDeparturesTab.vue`: the full board. Each line is a section of its directions, the next two runs then the later
/// ones as clock times; alerts lead, and the day's later runs are a tap away.
struct StopDeparturesTab: View {
    let board: StopBoardModel

    @Environment(\.openInApp) private var openInApp

    private static let laterShown = 6

    var body: some View {
        SwiftUI.TimelineView(.everyMinute) { context in
            content(now: context.date)
        }
    }

    private func content(now: Date) -> some View {
            let stop = board.board(now)
            return VStack(alignment: .leading, spacing: PlacePanel.blockSpacing) {
                if let code = board.info.code?.nilIfEmpty {
                    Text(verbatim: t("place.transit.stopCode", ["code": code])).font(.footnote).foregroundStyle(.secondary)
                }
                if TransitDepartures.isClosedForToday(stop.groups) {
                    Label("place.transit.noMoreToday", systemImage: "moon.zzz")
                        .font(.subheadline)
                        .foregroundStyle(.secondary)
                        .padding(12)
                        .frame(maxWidth: .infinity, alignment: .leading)
                        .background(Color(.tertiarySystemFill), in: .rect(cornerRadius: 12, style: .continuous))
                }
                ServiceAlerts(inEffect: board.inEffect(now), upcoming: board.upcoming(now), now: now, title: "place.transit.alerts.atThisStop")
                if stop.groups.isEmpty {
                    ContentUnavailableView {
                        Label("place.transit.noUpcomingDepartures", systemImage: "clock")
                    } description: {
                        Text("place.transit.checkBackLater")
                    }
                } else {
                    ForEach(stop.groups, id: \.routeKey) { group in section(group, now: now) }
                    if board.canLoadMore {
                        Button {
                            Task { await board.loadLater() }
                        } label: {
                            Text(LocalizedStringKey(board.isLoadingMore ? "place.transit.loadingMore" : "place.transit.showLaterDepartures"))
                                .frame(maxWidth: .infinity, minHeight: 44)
                        }
                        .buttonStyle(.borderless)
                        .disabled(board.isLoadingMore)
                    }
                }
                StationTransfers(stations: stop.transferStations, routes: board.info.routes, now: now, at: board.info.point, feedId: board.info.feedId)
                footer
            }
            .animation(.smooth, value: stop.groups.map(\.routeKey))
    }

    private func section(_ group: TransitDepartures.RouteGroup, now: Date) -> some View {
        let route = group.route
        let alert = TransitAlerts.worst(TransitAlerts.alerts(board.inEffect(now), routeId: route.id))
        return VStack(alignment: .leading, spacing: 8) {
            TransitLineLink(feedId: board.info.feedId, routeId: route.id) {
                HStack(spacing: 8) {
                    StationRouteBullet(routeId: route.id, shortName: route.shortName, longName: route.longName, color: route.color,
                                       textColor: route.textColor, routeType: RouteType.Value(gtfs: route.type), at: board.info.point, size: .md)
                    Text(verbatim: route.longName?.nilIfEmpty ?? route.shortName ?? "")
                        .font(.headline)
                        .lineLimit(1)
                    if let alert { ServiceAlertBadge(alert: alert) }
                    if board.info.feedId != nil {
                        Image(systemName: "chevron.right").font(.footnote.weight(.semibold)).foregroundStyle(.tertiary)
                    }
                }
                .frame(minHeight: 44)
                .contentShape(.rect)
                .accessibilityElement(children: .combine)
                .accessibilityAddTraits(.isHeader)
            }
            PlaceSection {
                ForEach(group.directions, id: \.headsign) { direction in
                    VStack(alignment: .leading, spacing: 2) {
                        DepartureRow(route: route, direction: direction, now: now, feedId: board.info.feedId, showsBullet: false, count: 2,
                                     countdownStop: board.countdownStop)
                        if direction.departures.count > 2 { later(direction.departures, now: now) }
                    }
                }
            }
        }
    }

    /// Runs three to eight as clock times, a new day's label before its first, then how many more.
    private func later(_ departures: [TransitDepartures.BoardDeparture], now: Date) -> some View {
        let shown = departures.dropFirst(2).prefix(Self.laterShown)
        let parts = shown.map { dep in
            [dep.dayLabel, TransitDepartures.clockTime(dep.departure, now: now)].compactMap { $0 }.joined(separator: " ")
        }
        let more = departures.count - 2 - shown.count
        return Text(verbatim: (parts + (more > 0 ? [t("place.transit.moreRuns", ["n": more])] : [])).joined(separator: ", "))
            .font(.subheadline.monospacedDigit())
            .foregroundStyle(.secondary)
            .padding(.bottom, 4)
    }

    @ViewBuilder
    private var footer: some View {
        let agency = board.departures.first?.agency
        VStack(alignment: .leading, spacing: 8) {
            if let name = agency?.name?.nilIfEmpty {
                if let url = SafeHref.url(agency?.url) {
                    Button { openInApp(url) } label: { Text(verbatim: t("place.transit.operatedBy", ["agency": name])) }
                        .buttonStyle(.borderless)
                } else {
                    Text(verbatim: t("place.transit.operatedBy", ["agency": name])).foregroundStyle(.secondary)
                }
            }
            if let onestop = board.info.onestopId, let url = URL(string: "https://www.transit.land/stops/\(onestop)") {
                Button { openInApp(url) } label: { Label("place.transit.viewOnTransitland", systemImage: "arrow.up.right.square") }
                    .buttonStyle(.borderless)
            }
        }
        .font(.footnote)
    }
}
