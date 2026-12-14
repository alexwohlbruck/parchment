import ParchmentKit
import SwiftUI

/// `PlaceVisitHistoryTab.vue` as a pushed list, as iOS lists Significant Locations: the totals, then each day's visits.
struct PlaceVisitsView: View {
    @Environment(Router.self) private var router
    let place: AppRoute

    private let store = PlaceVisitsStore.shared

    var body: some View {
        List {
            Group {
                if let history = store.history, history.totalVisits > 0 {
                    Section { totals(history) }
                    ForEach(PlaceVisits.byDay(history.recentVisits)) { day in
                        Section(TimelineDays.dayTitle(day.key, withYear: true)) {
                            ForEach(day.visits) { visit in
                                Button { open(visit) } label: { row(visit) }
                                    .foregroundStyle(.primary)
                            }
                        }
                    }
                } else if store.isLoading {
                    ProgressView().frame(maxWidth: .infinity).listRowBackground(Color.clear)
                }
            }
            .platterRows()
        }
        .listStyle(.insetGrouped)
        .groupedList()
        .environment(\.defaultMinListRowHeight, 44)
        .pageBar(title: Text("place.tabs.visits"))
        .toolbarTitleDisplayMode(.inline)
    }

    private func totals(_ history: PlaceVisitHistory) -> some View {
        VStack(alignment: .leading, spacing: 12) {
            HStack(alignment: .firstTextBaseline, spacing: 6) {
                Text(verbatim: history.totalVisits.formatted()).font(.largeTitle.bold()).monospacedDigit()
                Text(verbatim: t("timeline.visits.unit", count: history.totalVisits)).font(.body).foregroundStyle(.secondary)
            }
            Divider()
            HStack(alignment: .top, spacing: 8) {
                fact("timeline.visits.lastVisitLabel", history.lastVisit.flatMap(ISODate.parse).map(PlaceVisitsSummary.relative))
                fact("timeline.visits.sinceLabel", history.firstVisit.flatMap(ISODate.parse).map(PlaceVisitsSummary.monthYear))
                fact("timeline.visits.totalTime", PlaceVisits.totalDuration(history.totalDuration))
            }
        }
        .padding(.vertical, 6)
    }

    private func fact(_ label: LocalizedStringKey, _ value: String?) -> some View {
        VStack(alignment: .leading, spacing: 2) {
            Text(label).font(.caption).foregroundStyle(.secondary)
            Text(verbatim: value ?? "—").font(.subheadline.weight(.medium)).monospacedDigit().lineLimit(1).minimumScaleFactor(0.8)
        }
        .frame(maxWidth: .infinity, alignment: .leading)
        .accessibilityElement(children: .combine)
    }

    private func row(_ visit: PlaceVisitSummary) -> some View {
        HStack {
            Text(verbatim: timeRange(visit)).font(.body).monospacedDigit()
            Spacer()
            Text(verbatim: PlaceVisits.visitDuration(visit)).font(.subheadline).foregroundStyle(.secondary).monospacedDigit()
        }
        .contentShape(.rect)
    }

    private func timeRange(_ visit: PlaceVisitSummary) -> String {
        guard let start = ISODate.parse(visit.startTime), let end = ISODate.parse(visit.endTime) else { return "" }
        return "\(TimelineDays.timeLabel(start)) – \(TimelineDays.timeLabel(end))"
    }

    private func open(_ visit: PlaceVisitSummary) {
        guard let start = ISODate.parse(visit.startTime) else { return }
        router.push(.timeline(day: TimelineRanges.dayKey(start)))
    }
}
