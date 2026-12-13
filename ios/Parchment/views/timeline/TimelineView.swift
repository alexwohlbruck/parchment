import ParchmentKit
import SwiftUI

/// `Timeline.vue`: where the user has been over a range, from their own location tracker, drawn on the map behind
/// the sheet while it's open.
struct TimelineView: View {
    @Environment(Router.self) private var router
    let route: AppRoute

    private let store = TimelineStore.shared
    private let integrations = IntegrationsStore.shared
    private let auth = AuthStore.shared
    private let app = AppStore.shared
    @Environment(MapStore.self) private var map
    @Environment(WindowScope.self) private var scope

    var body: some View {
        content
            .navigationTitle("timeline.title")
            .toolbar {
                if gate == .open && AppPlatform.recordsLocationInBackground && !LocationRecordingStore.shared.settings.enabled {
                    ToolbarItem(placement: .topBarTrailing) {
                        Menu {
                            Button("locationRecording.timelineEntry", systemImage: "record.circle") {
                                router.push(.behavior(section: "location-history"))
                            }
                        } label: {
                            Label("general.more", systemImage: "ellipsis")
                        }
                    }
                }
                SheetCloseRoom()
            }
            .task(id: gate) { start() }
            .onChange(of: store.drawing) { _, drawing in
                if let points = drawing?.points, !points.isEmpty { map.fit(points, maxZoom: 15) }
            }
            .onDisappear { store.clear() }
    }

    @ViewBuilder private var content: some View {
        switch gate {
        case .locked:
            unavailable("subscription.upgradeBanner.title", "subscription.upgradeBanner.description", systemImage: "lock")
        case .waiting:
            ProgressView().frame(maxWidth: .infinity, maxHeight: .infinity)
        case .noIntegration:
            ContentUnavailableView {
                Label("timeline.noIntegration.title", systemImage: "clock.arrow.circlepath")
            } description: {
                Text("timeline.noIntegration.description") + Text(verbatim: "\n\n") + Text("timeline.noIntegration.details").foregroundStyle(.tertiary)
            } actions: {
                Button("timeline.noIntegration.configure") { router.push(.integrations(capability: "locationHistory")) }
                    .buttonStyle(.borderedProminent)
            }
        case .open:
            list
        }
    }

    private var list: some View {
        List {
            Section {
                VStack(spacing: 12) {
                    TimelineRangeBar(range: store.range, onShift: shift, onPickDay: pickDay)
                    TimelinePresetPicker(selected: TimelineRanges.matchingPreset(store.range)) { store.setRange(TimelineRanges.preset($0)) }
                    if !store.dailyStats.isEmpty {
                        DailyDistanceChart(stats: store.dailyStats, range: store.range, units: app.unitSystem, onPick: pickDay)
                            .padding(.top, 4)
                    }
                    if !store.entries.isEmpty {
                        TimelineTotals(summary: TimelineDays.summarize(store.entries), units: app.unitSystem)
                    }
                }
                .listRowSeparator(.hidden)
            }
            daySections(TimelineDays.group(store.entries, rangeStart: store.range.start))
            Section {
                status
                    .frame(maxWidth: .infinity)
                    .padding(.top, 24)
                    .listRowSeparator(.hidden)
                    .listRowBackground(Color.clear)
            }
        }
        .listStyle(.plain)
        .contentMargins(.top, 0, for: .scrollContent)
        .environment(\.defaultMinListRowHeight, 44)
        .animation(.smooth, value: store.entries.map(\.id))
    }

    @ViewBuilder private func daySections(_ days: [TimelineDay]) -> some View {
        let single = Calendar.current.isDate(store.range.start, inSameDayAs: store.range.end)
        ForEach(days) { day in
            Section {
                ForEach(day.entries) { entry in
                    row(entry, dayKey: day.key)
                        .listRowInsets(EdgeInsets(top: 0, leading: 16, bottom: 0, trailing: 16))
                        .listRowSeparator(.hidden)
                }
            } header: {
                if !single { dayHeader(day) }
            }
        }
    }

    @ViewBuilder private func row(_ entry: LocationHistoryEntry, dayKey: String) -> some View {
        switch entry {
        case .stop(let stop):
            TimelineStopRow(stop: stop, dayKey: dayKey) { open(stop) }
        case .segment(let segment):
            TimelineSegmentRow(segment: segment, dayKey: dayKey, units: app.unitSystem)
        }
    }

    private func open(_ stop: LocationHistoryStop) {
        switch TimelineStopTarget.resolve(stop, bookmark: SavedPlacesStore().bookmark(id:)) {
        case .place(let place, let route): scope.places.open(place, route: route)
        case .point(let point): map.frame(.fly(point, zoom: 16))
        }
    }

    private func dayHeader(_ day: TimelineDay) -> some View {
        HStack(alignment: .firstTextBaseline) {
            Text(verbatim: TimelineDays.dayTitle(day.key)).font(.headline).foregroundStyle(.primary)
            Spacer()
            Text(verbatim: dayMeta(day.summary)).font(.caption).foregroundStyle(.secondary).monospacedDigit()
        }
    }

    private func dayMeta(_ summary: TimelineSummary) -> String {
        var parts: [String] = []
        if summary.places > 0 { parts.append(t("timeline.placeCount", ["n": summary.places], count: summary.places)) }
        if summary.distance > 0 { parts.append(TimelineDays.formatDistance(summary.distance, units: app.unitSystem)) }
        return parts.joined(separator: " · ")
    }

    @ViewBuilder private var status: some View {
        if store.isLoading {
            ProgressView()
        } else if let failure = store.failure {
            if failure == .noAccess {
                unavailable("subscription.upgradeBanner.title", "subscription.upgradeBanner.description", systemImage: "lock")
            } else {
                ContentUnavailableView {
                    Label("timeline.loadFailed", systemImage: "clock.arrow.circlepath")
                } actions: {
                    if failure == .trackerDown || integrations.isDegraded(DawarichConfig.integrationId) {
                        Button("timeline.checkIntegration") { router.push(.integrations(focus: "dawarich")) }
                    }
                }
            }
        } else if store.data != nil, store.entries.isEmpty {
            ContentUnavailableView("timeline.noEvents", systemImage: "clock.arrow.circlepath")
        }
    }

    private func unavailable(_ title: String, _ description: String, systemImage: String) -> some View {
        let tier = t("settings.billing.plan.basic")
        return ContentUnavailableView(t(title, ["tier": tier]), systemImage: systemImage, description: Text(verbatim: t(description, ["tier": tier])))
    }

    // MARK: Behaviour

    private var hasAccess: Bool {
        isFixture || auth.permissions.isEmpty || auth.hasPermission(.only(.locationSharing))
    }

    private var gate: TimelineGate {
        TimelineGate.of(hasAccess: hasAccess, integrationsSettled: integrations.isSettled,
                        locationHistoryActive: isFixture || integrations.isLocationHistoryActive)
    }

    private func start() {
        #if DEBUG
        if isFixture { return store.showFixture(TimelineFixture.history) }
        #endif
        guard gate == .open else { return store.clear() }
        if case .timeline(let day) = route, let range = TimelineRanges.day(query: day) {
            store.setRange(range)
        } else {
            store.load()
        }
    }

    private func shift(_ direction: Int) {
        store.setRange(TimelineRanges.shift(store.range, by: direction))
    }

    private func pickDay(_ date: Date) {
        store.setRange(TimelineRanges.day(date))
    }

    private var isFixture: Bool {
        #if DEBUG
        LaunchOptions.timelineFixture
        #else
        false
        #endif
    }
}
