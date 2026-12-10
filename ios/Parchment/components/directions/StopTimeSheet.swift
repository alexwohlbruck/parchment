import ParchmentKit
import SwiftUI

/// A time on one stop, as `WaypointTimePopover.vue` in its stop, origin and destination modes: leave after or arrive by,
/// a day, a time bounded by the stop's window, quick offsets, Any time and how long to stay. Nothing applies until Done.
struct StopTimeSheet: View {
    enum Day: Hashable { case today, tomorrow, other }

    let role: WaypointRole
    let constraint: WaypointTimeConstraint?
    let previous: WaypointTimeConstraint?
    let next: WaypointTimeConstraint?
    let arrivesAt: Date?
    let window: StopWindow
    let label: String
    let onApply: (WaypointTimeConstraint?) -> Void

    @Environment(\.dismiss) private var dismiss
    @Environment(\.locale) private var locale
    @State private var mode: WaypointTimeMode
    @State private var date: Date
    @State private var timed: Bool
    @State private var dwell: Int?

    init(role: WaypointRole, constraint: WaypointTimeConstraint?, previous: WaypointTimeConstraint?, next: WaypointTimeConstraint?,
         arrivesAt: Date?, window: StopWindow, label: String, onApply: @escaping (WaypointTimeConstraint?) -> Void) {
        self.role = role
        self.constraint = constraint
        self.previous = previous
        self.next = next
        self.arrivesAt = arrivesAt
        self.window = window
        self.label = label
        self.onApply = onApply
        let baseline = WaypointTime.roundUpToFive(window.earliest ?? WaypointTime.roundUpToFive(arrivesAt ?? .now))
        _mode = State(initialValue: constraint?.mode ?? (role == .destination ? .arriveBy : .departAfter))
        _date = State(initialValue: WaypointTime.roundUpToFive(constraint?.date ?? baseline))
        _timed = State(initialValue: constraint == nil || constraint?.time != nil)
        _dwell = State(initialValue: constraint?.dwellTime)
    }

    var body: some View {
        NavigationStack {
            Form {
                if role == .via {
                    Picker("directions.waypointTime.when", selection: $mode) {
                        Text("directions.waypointTime.leaveAfter").tag(WaypointTimeMode.departAfter)
                        Text("directions.waypointTime.arriveBy").tag(WaypointTimeMode.arriveBy)
                    }
                    .pickerStyle(.segmented)
                    .listRowBackground(Color.clear)
                    .listRowInsets(EdgeInsets())
                }
                Section {
                    Picker("directions.waypointTime.when", selection: day) {
                        Text("directions.waypointTime.today").tag(Day.today)
                        Text("directions.waypointTime.tomorrow").tag(Day.tomorrow)
                        Text("directions.waypointTime.other").tag(Day.other)
                    }
                    .pickerStyle(.segmented)
                    if day.wrappedValue == .other {
                        DatePicker("directions.waypointTime.other", selection: timedDate, in: range, displayedComponents: .date)
                    }
                    DatePicker("directions.waypointTime.when", selection: timedDate, in: range, displayedComponents: .hourAndMinute)
                        .datePickerStyle(.wheel)
                        .labelsHidden()
                        .frame(maxWidth: .infinity)
                        .opacity(timed ? 1 : 0.4)
                    offsets
                } header: {
                    if let arrivesAt, constraint?.time == nil {
                        Text(verbatim: t("directions.waypointTime.arriving", ["time": TripDisplay.clock(arrivesAt, locale: locale)]))
                    }
                } footer: {
                    if let warning {
                        Label { Text(verbatim: warning) } icon: { Image(systemName: "exclamationmark.triangle.fill") }
                            .foregroundStyle(.orange)
                    }
                }
                if role == .via {
                    Section("directions.waypointTime.stay") {
                        HStack(spacing: 8) {
                            ForEach(WaypointTime.dwellOptions, id: \.self) { minutes in
                                Button { dwell = dwell == minutes ? nil : minutes } label: {
                                    Text(verbatim: WaypointTime.formatDwell(minutes)).frame(maxWidth: .infinity)
                                }
                                .buttonStyle(.bordered)
                                .tint(dwell == minutes ? Theme.primary : .secondary)
                                .accessibilityAddTraits(dwell == minutes ? .isSelected : [])
                            }
                        }
                    }
                }
                if constraint != nil {
                    Section {
                        Button("general.remove", role: .destructive) {
                            onApply(nil)
                            dismiss()
                        }
                        .frame(maxWidth: .infinity)
                    }
                }
            }
            .navigationTitle(Text(verbatim: heading))
            .navigationBarTitleDisplayMode(.inline)
            .toolbar {
                ToolbarItem(placement: .cancellationAction) {
                    Button(role: .cancel) { dismiss() }
                }
                ToolbarItem(placement: .confirmationAction) {
                    Button("general.done", role: .confirm) {
                        onApply(WaypointTime.build(mode: role == .via ? mode : (role == .destination ? .arriveBy : .departAfter),
                                                   time: timed ? date : nil, dwellMinutes: dwell))
                        dismiss()
                    }
                }
            }
        }
        .sheetDetents([.medium, .large])
    }

    private var heading: String {
        switch role {
        case .origin: String(localized: "directions.waypointTime.leave")
        case .destination: String(localized: "directions.waypointTime.arrive")
        case .via: label.trimmingCharacters(in: .whitespaces).nilIfEmpty ?? String(localized: "directions.waypointTime.thisStop")
        }
    }

    /// Quick offsets, with Any time first on a stop that can be left whenever its stay is up.
    private var offsets: some View {
        HStack(spacing: 8) {
            if role == .via {
                Button("directions.waypointTime.anyTime") { timed.toggle() }
                    .buttonStyle(.bordered)
                    .tint(timed ? .secondary : Theme.primary)
            }
            ForEach(WaypointTime.quickOffsets, id: \.self) { minutes in
                Button { shift(minutes) } label: { Text(verbatim: "+\(WaypointTime.formatDwell(minutes))").lineLimit(1) }
                    .buttonStyle(.bordered)
                    .tint(.secondary)
            }
        }
        .controlSize(.small)
        .foregroundStyle(.primary)
        .frame(maxWidth: .infinity)
    }

    private var timedDate: Binding<Date> {
        Binding(get: { date }, set: {
            date = $0
            timed = true
        })
    }

    private var day: Binding<Day> {
        Binding(get: {
            let calendar = Calendar.current
            return calendar.isDateInToday(date) ? .today : calendar.isDateInTomorrow(date) ? .tomorrow : .other
        }, set: { day in
            let calendar = Calendar.current
            let base: Date? = switch day {
            case .today: .now
            case .tomorrow: calendar.date(byAdding: .day, value: 1, to: .now)
            case .other: calendar.date(byAdding: .day, value: 2, to: .now)
            }
            let time = calendar.dateComponents([.hour, .minute], from: date)
            if let base, let moved = calendar.date(bySettingHour: time.hour ?? 0, minute: time.minute ?? 0, second: 0, of: base) {
                withAnimation(.smooth) { date = moved }
            }
            timed = true
        })
    }

    /// The stop's window: not before the legs before it run, not after a deadline further along.
    private var range: ClosedRange<Date> {
        let lower = window.earliest ?? .distantPast
        let upper = max(window.latest ?? .distantFuture, lower)
        return lower...upper
    }

    private func shift(_ minutes: Int) {
        var shifted = (timed ? date : WaypointTime.roundUpToFive(window.earliest ?? .now)).addingTimeInterval(Double(minutes) * 60)
        if let latest = window.latest, shifted > latest { shifted = latest }
        date = shifted
        timed = true
    }

    private var warning: String? {
        WaypointTime.warning(time: timed ? date : nil, dwellMinutes: dwell, previous: previous, next: next, locale: locale)
    }
}
