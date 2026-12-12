import ParchmentKit
import SwiftUI

/// A line's next runs at one station (31d), each with *Count down*, and the line's alert when one is in effect.
struct LineDeparturesView: View {
    let station: NearbyStation
    let line: NearbyStation.Line

    @State private var session = WatchSessionStore.shared
    @State private var alerts: [ServiceAlert] = []
    @State private var counting = Set<Date>(WatchGlancesFile.read().countdowns.map(\.departs))

    var body: some View {
        TimelineView(.everyMinute) { timeline in
            List {
                Section {
                    ForEach(line.departures.filter { $0 > timeline.date }, id: \.self) { departs in
                        Button {
                            Task { await countDown(departs) }
                        } label: {
                            Label {
                                VStack(alignment: .leading) {
                                    Text(verbatim: countdown(departs, now: timeline.date))
                                        .font(.headline)
                                        .monospacedDigit()
                                    Text(counting.contains(departs) ? t("watch.departure.counting") : t("watch.departure.countDown"))
                                        .font(.footnote)
                                        .foregroundStyle(counting.contains(departs) ? AnyShapeStyle(.secondary) : AnyShapeStyle(.tint))
                                }
                            } icon: {
                                Image(systemName: counting.contains(departs) ? "bell.fill" : "bell")
                            }
                        }
                        .disabled(counting.contains(departs))
                    }
                } header: {
                    Label {
                        Text(verbatim: line.headsign)
                    } icon: {
                        LineBadge(bullet: line.bullet, alert: line.alert)
                    }
                } footer: {
                    Text(verbatim: station.name)
                }
                ForEach(alerts) { alert in
                    Label(alert.header, systemImage: "exclamationmark.triangle.fill")
                        .symbolRenderingMode(.multicolor)
                        .font(.footnote)
                }
            }
        }
        .navigationTitle(Text(verbatim: line.bullet.label))
        .task { await loadAlerts() }
    }

    /// "4 min · 8:51".
    private func countdown(_ departs: Date, now: Date) -> String {
        let minutes = Int(departs.timeIntervalSince(now) / 60)
        let clock = departs.formatted(date: .omitted, time: .shortened)
        return TransitDepartures.countdown(minutes: minutes).map { "\($0) · \(clock)" } ?? clock
    }

    private func countDown(_ departs: Date) async {
        let countdown = DepartureCountdown(station: station.name, line: line, departs: departs)
        counting.insert(departs)
        GlanceService.update(.nearby, force: true) { glances in
            glances.countdowns = glances.liveCountdowns(now: .now).filter { $0.id != countdown.id } + [countdown]
        }
        await WatchNotifications.countDown(countdown)
    }

    private func loadAlerts() async {
        guard line.alert else { return }
        #if DEBUG
        if LaunchFixture.name != nil {
            return alerts = [ServiceAlert(id: "fixture", header: "No \(line.bullet.label) trains between Queensboro Plaza and 74 St.")]
        }
        #endif
        let found = (try? await TransitAlertsService.fetch(AlertQuery(feedId: station.feedId, routeIds: [line.routeId]), api: session.api)) ?? []
        alerts = found.filter { TransitAlerts.isInEffect($0, now: .now) }
    }
}
