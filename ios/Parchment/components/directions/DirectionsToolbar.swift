import ParchmentKit
import SwiftUI

/// When, Sort, View, Route preferences and Refresh under the stops, as `Directions.vue`'s toolbar row: small bordered
/// buttons, Sort and View as pull-down menus.
struct DirectionsToolbar: View {
    let store: DirectionsStore
    let onWhen: () -> Void
    var onPreferences: () -> Void = {}

    @Environment(\.locale) private var locale
    @State private var spins = 0

    var body: some View {
        HStack(spacing: 8) {
            Button(action: onWhen) {
                Label { Text(verbatim: whenLabel).lineLimit(1) } icon: { Image(systemName: "clock") }
                    .contentTransition(.numericText())
            }
            .tint(store.departureTime != nil || store.arriveBy != nil ? Theme.primary : .secondary)
            .layoutPriority(1)
            Spacer(minLength: 0)
            sortMenu
            viewMenu
            Button(action: onPreferences) { Image(systemName: "slider.horizontal.3") }
                .accessibilityLabel(Text("directions.preferences.title"))
            if store.trips != nil {
                Button {
                    spins += 1
                    store.refresh()
                } label: {
                    Image(systemName: "arrow.clockwise")
                        .symbolEffect(.rotate, options: .speed(1.5), value: spins)
                }
                .disabled(store.refreshing)
                .accessibilityLabel(Text("directions.refresh"))
                .transition(.opacity)
            }
        }
        .buttonStyle(.bordered)
        .controlSize(.small)
        .tint(.secondary)
        .foregroundStyle(.primary)
        .animation(.smooth, value: store.trips == nil)
    }

    private var sortMenu: some View {
        Menu {
            Picker("directions.sort.balanced", selection: Binding(get: { store.effectiveSort }, set: { store.setSort($0) })) {
                ForEach(TripRequest.sorts, id: \.self) { Text(t("directions.sort." + $0)).tag($0) }
            }
            .pickerStyle(.inline)
        } label: {
            ViewThatFits(in: .horizontal) {
                Label { Text(t("directions.sort." + store.effectiveSort)).lineLimit(1) } icon: {
                    Image(systemName: "arrow.up.arrow.down")
                }
                .fixedSize()
                Image(systemName: "arrow.up.arrow.down")
            }
        }
        .accessibilityLabel(Text(t("directions.sort." + store.effectiveSort)))
    }

    private var viewMenu: some View {
        Menu {
            Picker("directions.view.title", selection: Binding(get: { store.tripView }, set: { store.tripView = $0 })) {
                Label("directions.view.timeline", systemImage: "chart.bar.xaxis").tag(TripView.timeline)
                Label("directions.view.list", systemImage: "list.bullet").tag(TripView.list)
            }
            .pickerStyle(.inline)
            Toggle("directions.view.group", isOn: Binding(get: { store.groupTrips }, set: { store.groupTrips = $0 }))
        } label: {
            Image(systemName: store.tripView == .timeline ? "chart.bar.xaxis" : "list.bullet")
                .contentTransition(.symbolEffect(.replace))
        }
        .accessibilityLabel(Text("directions.view.title"))
    }

    private var whenLabel: String {
        if let depart = store.departureTime.flatMap(ISODate.parse) {
            return t("directions.waypointTime.leaveAtTime", ["time": Self.when(depart, locale: locale)])
        }
        if let arrive = store.arriveBy.flatMap(ISODate.parse) {
            return t("directions.waypointTime.arriveByTime", ["time": Self.when(arrive, locale: locale)])
        }
        return String(localized: "directions.waypointTime.nowShort")
    }

    /// Today shows the clock; another day puts the date in front of it.
    static func when(_ date: Date, locale: Locale) -> String {
        let clock = TripDisplay.clock(date, locale: locale)
        guard !Calendar.current.isDateInToday(date) else { return clock }
        return "\(date.formatted(.dateTime.month(.abbreviated).day().locale(locale))), \(clock)"
    }
}
