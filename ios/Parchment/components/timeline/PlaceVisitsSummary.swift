import ParchmentKit
import SwiftUI

/// `PlaceVisitHistoryWidget.vue`: "You've visited 12 times" in a place's Overview, opening every visit by day.
struct PlaceVisitsSummary: View {
    @Environment(Router.self) private var router
    let place: Place
    let route: AppRoute

    private let store = PlaceVisitsStore.shared

    var body: some View {
        let request = Self.request(for: place)
        Group {
            if let history = store.visits(for: request) {
                PlaceSection {
                    Button { router.push(.placeVisits(of: route)) } label: { row(history) }
                        .buttonStyle(.plain)
                }
                .onAppear {
                    // `?tab=visits`, the web's link to the tab, opens the list once there's one to show.
                    guard route.placeQuery?.tab == "visits" else { return }
                    router.setQuery(PlaceQuery(tab: nil, complex: route.placeQuery?.complex ?? false), for: route)
                    router.push(.placeVisits(of: route.with(PlaceQuery(tab: nil, complex: route.placeQuery?.complex ?? false))))
                }
            } else if store.isLoading(request) {
                RoundedRectangle(cornerRadius: 12, style: .continuous).fill(Color(.tertiarySystemFill)).frame(height: 64)
            }
        }
    }

    /// Asks for the open place's visits; run by the place panel, since this view is empty until they arrive.
    static func load(for place: Place) async {
        #if DEBUG
        if isFixture { PlaceVisitsStore.shared.fixture = TimelineFixture.visits }
        #endif
        await PlaceVisitsStore.shared.load(request(for: place))
    }

    private func row(_ history: PlaceVisitHistory) -> some View {
        HStack(spacing: 12) {
            Image(systemName: "clock.arrow.circlepath")
                .font(.subheadline.weight(.semibold))
                .foregroundStyle(.tint)
                .frame(width: 32, height: 32)
                .background(.tint.opacity(0.15), in: .circle)
            VStack(alignment: .leading, spacing: 2) {
                Text(verbatim: t("timeline.visits.count", ["n": history.totalVisits], count: history.totalVisits)).font(.body)
                Text(verbatim: Self.detail(history)).font(.subheadline).foregroundStyle(.secondary).monospacedDigit().lineLimit(2)
            }
            Spacer(minLength: 0)
            Image(systemName: "chevron.right").font(.footnote.weight(.semibold)).foregroundStyle(.tertiary)
        }
        .frame(minHeight: 44)
        .contentShape(.rect)
    }

    static func detail(_ history: PlaceVisitHistory) -> String {
        var parts: [String] = []
        if let last = history.lastVisit.flatMap(ISODate.parse) { parts.append(t("timeline.visits.lastVisit", ["time": relative(last)])) }
        if history.totalVisits > 1, let first = history.firstVisit.flatMap(ISODate.parse) {
            parts.append(t("timeline.visits.since", ["date": monthYear(first)]))
        }
        parts.append(t("timeline.visits.total", ["duration": PlaceVisits.totalDuration(history.totalDuration)]))
        return parts.joined(separator: " · ")
    }

    static func relative(_ date: Date) -> String {
        date.formatted(Date.RelativeFormatStyle(presentation: .named, unitsStyle: .wide))
    }

    static func monthYear(_ date: Date) -> String {
        date.formatted(.dateTime.month(.abbreviated).year())
    }

    /// Only with an active tracker, access, and a centre; otherwise nothing is asked for.
    static func request(for place: Place) -> PlaceVisitRequest? {
        guard let geometry = place.geometry?.value else { return nil }
        let auth = AuthStore.shared
        let allowed = auth.isSignedIn && IntegrationsStore.shared.isLocationHistoryActive
            && (auth.permissions.isEmpty || auth.hasPermission(.only(.locationSharing)))
        guard allowed || isFixture else { return nil }
        return PlaceVisitRequest(center: geometry.center, bounds: geometry.bounds)
    }

    private static var isFixture: Bool {
        #if DEBUG
        LaunchOptions.timelineFixture
        #else
        false
        #endif
    }
}
