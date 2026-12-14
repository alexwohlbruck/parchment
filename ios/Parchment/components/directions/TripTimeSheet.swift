import ParchmentKit
import SwiftUI

/// When to travel, as `WaypointTimePopover.vue` in its trip mode: leave after or arrive by, a day and a time.
/// Leave now clears it; Done applies.
struct TripTimeSheet: View {
    enum Kind: Hashable { case leaveAfter, arriveBy }
    enum Day: Hashable { case today, tomorrow, other }

    let departureTime: String?
    let arriveBy: String?
    let onApply: (_ departureTime: String?, _ arriveBy: String?) -> Void

    @Environment(\.dismiss) private var dismiss
    @State private var kind: Kind
    @State private var day: Day
    @State private var date: Date

    init(departureTime: String?, arriveBy: String?, onApply: @escaping (String?, String?) -> Void) {
        self.departureTime = departureTime
        self.arriveBy = arriveBy
        self.onApply = onApply
        let set = arriveBy.flatMap(ISODate.parse) ?? departureTime.flatMap(ISODate.parse)
        let start = max(set ?? .now, .now)
        _kind = State(initialValue: arriveBy != nil ? .arriveBy : .leaveAfter)
        _date = State(initialValue: start)
        let calendar = Calendar.current
        _day = State(initialValue: calendar.isDateInToday(start) ? .today : calendar.isDateInTomorrow(start) ? .tomorrow : .other)
    }

    var body: some View {
        NavigationStack {
            GroupedForm {
                Picker("directions.waypointTime.when", selection: $kind) {
                    Text("directions.waypointTime.leaveAfter").tag(Kind.leaveAfter)
                    Text("directions.waypointTime.arriveBy").tag(Kind.arriveBy)
                }
                .pickerStyle(.segmented)
                .listRowBackground(Color.clear)
                .listRowInsets(EdgeInsets())
                Section {
                    Picker("directions.waypointTime.when", selection: $day.animation(.smooth)) {
                        Text("directions.waypointTime.today").tag(Day.today)
                        Text("directions.waypointTime.tomorrow").tag(Day.tomorrow)
                        Text("directions.waypointTime.other").tag(Day.other)
                    }
                    .pickerStyle(.segmented)
                    if day == .other {
                        DatePicker("directions.waypointTime.other", selection: $date, in: Calendar.current.startOfDay(for: .now)...,
                                   displayedComponents: .date)
                    }
                    DatePicker("directions.waypointTime.when", selection: $date, in: earliest...,
                               displayedComponents: .hourAndMinute)
                        .datePickerStyle(.wheel)
                        .labelsHidden()
                        .frame(maxWidth: .infinity)
                }
            }
            .navigationTitle("directions.waypointTime.when")
            .navigationBarTitleDisplayMode(.inline)
            .toolbar {
                BarItem(placement: .cancellationAction) {
                    Button("directions.waypointTime.now") {
                        onApply(nil, nil)
                        dismiss()
                    }
                }
                ToolbarItem(placement: .confirmationAction) {
                    Button("general.done", role: .confirm) {
                        let iso = ISODate.format(resolved)
                        kind == .leaveAfter ? onApply(iso, nil) : onApply(nil, iso)
                        dismiss()
                    }
                }
            }
            .onChange(of: day) { _, day in date = moved(date, to: day) }
        }
        .sheetDetents([.medium, .large])
    }

    /// Today's times can't be earlier than now.
    private var earliest: Date {
        day == .today ? Calendar.current.date(bySetting: .second, value: 0, of: .now) ?? .now : .distantPast
    }

    private var resolved: Date { max(moved(date, to: day), day == .today ? .now : .distantPast) }

    /// The same clock time on the chosen day.
    private func moved(_ date: Date, to day: Day) -> Date {
        let calendar = Calendar.current
        let target: Date
        switch day {
        case .today: target = .now
        case .tomorrow: target = calendar.date(byAdding: .day, value: 1, to: .now) ?? .now
        case .other: return date
        }
        let time = calendar.dateComponents([.hour, .minute], from: date)
        return calendar.date(bySettingHour: time.hour ?? 0, minute: time.minute ?? 0, second: 0, of: target) ?? date
    }
}
