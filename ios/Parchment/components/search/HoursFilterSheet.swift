import ParchmentKit
import SwiftUI

/// The hours filter, as `HoursFilter.vue`: open now, open at or open until a time on a day, with a live count of what
/// it would leave. Swiping it away discards the draft.
struct HoursFilterSheet: View {
    @Environment(WindowScope.self) private var scope
    @Environment(\.dismiss) private var dismiss
    @Environment(\.locale) private var locale
    @State private var mode: HoursFilter.Mode = .now
    /// Nil is today, or tomorrow once Open at's time has passed.
    @State private var day: Int?
    @State private var time = Date.now
    @State private var height: CGFloat = 320

    @Environment(SearchStore.self) private var store
    private var service: SearchResultsService { scope.searchResults }
    private let calendar = Calendar.current

    static let stepMinutes = 5

    var body: some View {
        VStack(spacing: 16) {
            Picker("search.hours.label", selection: $mode) {
                Text("search.hours.modes.now").tag(HoursFilter.Mode.now)
                Text("search.hours.modes.at").tag(HoursFilter.Mode.at)
                Text("search.hours.modes.until").tag(HoursFilter.Mode.until)
            }
            .pickerStyle(.segmented)

            if mode != .now {
                dayRow
                StepTimePicker(date: $time, minuteInterval: Self.stepMinutes)
                    .frame(height: 160)
            }

            footer
        }
        .padding(.horizontal, 20)
        .padding(.top, 24)
        .padding(.bottom, 12)
        .onGeometryChange(for: CGFloat.self) { $0.size.height } action: { height = $0 }
        .sheetDetents([.height(height)])
        .presentationDragIndicator(.visible)
        .animation(.smooth, value: mode)
        .onAppear(perform: loadDraft)
    }

    // MARK: Day

    private var dayRow: some View {
        ScrollView(.horizontal) {
            HStack(spacing: 6) {
                ForEach(days, id: \.offset) { item in
                    let selected = day == item.value
                    Button { day = item.value } label: {
                        Text(verbatim: item.label).frame(minWidth: 36)
                    }
                    .buttonStyle(.bordered)
                    .buttonBorderShape(.capsule)
                    .controlSize(.small)
                    .tint(selected ? Theme.primary : .primary)
                    .accessibilityAddTraits(selected ? .isSelected : [])
                }
            }
        }
        .scrollIndicators(.hidden)
        .scrollClipDisabled()
    }

    /// The next time the clock reads the dialled time, then the six days after it.
    private var days: [(offset: Int, value: Int?, label: String)] {
        let today = calendar.component(.weekday, from: .now) - 1
        let first = today + (isTomorrow ? 1 : 0)
        return (0..<7).map { offset in
            let weekday = (first + offset) % 7
            return offset == 0
                ? (0, nil, String(localized: isTomorrow ? "search.hours.tomorrow" : "search.hours.today"))
                : (offset, weekday, HoursFilter.weekdayLabel(weekday, locale: locale))
        }
    }

    /// "Today" at a time already gone means the next time the clock reads it.
    private var isTomorrow: Bool {
        guard mode == .at, day == nil else { return false }
        let now = calendar.dateComponents([.hour, .minute], from: .now)
        return minutes(clock) < (now.hour ?? 0) * 60 + (now.minute ?? 0)
    }

    // MARK: Footer

    private var footer: some View {
        HStack(spacing: 12) {
            Text(verbatim: outcome)
                .font(.footnote)
                .monospacedDigit()
                .foregroundStyle(.secondary)
                .frame(maxWidth: .infinity, alignment: .leading)
            if store.filterValues[SearchFilters.hoursId] != nil {
                Button("search.hours.clear") {
                    service.setFilter(SearchFilters.hoursId, nil)
                    dismiss()
                }
                .buttonStyle(.borderless)
            }
            Button("search.hours.apply") {
                service.setFilter(SearchFilters.hoursId, .string(draft.serialized))
                dismiss()
            }
            .buttonStyle(.borderedProminent)
        }
    }

    private var outcome: String {
        let preview = store.previewHours(draft.serialized)
        let open = preview.matches > 0
            ? t("search.hours.preview.open", ["count": preview.matches.formatted(.number.locale(locale))])
            : String(localized: "search.hours.preview.none")
        guard preview.unlisted > 0 else { return open }
        return open + " · " + t("search.hours.preview.noHours", ["count": preview.unlisted.formatted(.number.locale(locale))])
    }

    // MARK: Draft

    private var clock: String {
        let parts = calendar.dateComponents([.hour, .minute], from: time)
        return String(format: "%02d:%02d", parts.hour ?? 0, parts.minute ?? 0)
    }

    private var draft: HoursFilter {
        switch mode {
        case .now: .now
        case .at: .at(time: clock, day: day)
        case .until: .until(time: clock, day: day)
        }
    }

    private func minutes(_ clock: String) -> Int {
        let parts = clock.split(separator: ":").compactMap { Int($0) }
        return parts.count == 2 ? parts[0] * 60 + parts[1] : 0
    }

    /// The current filter, else Open now with the dial at the next whole hour. A saved day that is today shows as
    /// Today, and a time off the dial's steps rounds to the nearest.
    private func loadDraft() {
        let current = HoursFilter(store.filterValues[SearchFilters.hoursId]?.string)
        mode = current?.mode ?? .now
        let today = calendar.component(.weekday, from: .now) - 1
        switch current {
        case .at(let saved, let savedDay), .until(let saved, let savedDay):
            day = savedDay == today ? nil : savedDay
            let rounded = Int((Double(minutes(saved)) / Double(Self.stepMinutes)).rounded()) * Self.stepMinutes % 1440
            time = calendar.date(bySettingHour: rounded / 60, minute: rounded % 60, second: 0, of: .now) ?? .now
        default:
            day = nil
            let hour = (calendar.component(.hour, from: .now) + 1) % 24
            time = calendar.date(bySettingHour: hour, minute: 0, second: 0, of: .now) ?? .now
        }
    }
}

/// The system time wheel in fixed steps, which SwiftUI's `DatePicker` can't set.
private struct StepTimePicker: UIViewRepresentable {
    @Binding var date: Date
    let minuteInterval: Int

    func makeUIView(context: Context) -> UIDatePicker {
        let picker = UIDatePicker()
        picker.datePickerMode = .time
        picker.preferredDatePickerStyle = .wheels
        picker.minuteInterval = minuteInterval
        picker.addTarget(context.coordinator, action: #selector(Coordinator.changed(_:)), for: .valueChanged)
        return picker
    }

    func updateUIView(_ picker: UIDatePicker, context: Context) {
        context.coordinator.date = $date
        if picker.date != date { picker.date = date }
    }

    func makeCoordinator() -> Coordinator { Coordinator(date: $date) }

    final class Coordinator: NSObject {
        var date: Binding<Date>

        init(date: Binding<Date>) {
            self.date = date
        }

        @objc func changed(_ picker: UIDatePicker) {
            date.wrappedValue = picker.date
        }
    }
}
