import SwiftUI

/// The time every active temporal layer draws: the shown time with a Now toggle, a Monday-first day strip and
/// a time-of-day slider (`MapTimeControl.vue`).
struct MapTimeControl: View {
    private let store = MapTimeStore.shared

    var body: some View {
        VStack(alignment: .leading, spacing: 12) {
            HStack {
                Text(store.time, format: .dateTime.weekday(.abbreviated).hour().minute())
                    .font(.body.weight(.medium))
                    .monospacedDigit()
                Spacer()
                Toggle(isOn: Binding(get: { store.isLive }, set: { if $0 { store.goLive() } })) {
                    Label("layers.time.now", systemImage: "dot.radiowaves.left.and.right")
                }
                .toggleStyle(.button)
                .buttonBorderShape(.capsule)
                .controlSize(.small)
            }

            Picker("layers.time.title", selection: Binding(
                get: { store.displayDay },
                set: { store.setFixedTime(day: $0, minutes: store.displayMinutes) }
            )) {
                ForEach(Self.weekdays.indices, id: \.self) { day in
                    Text(Self.weekdays[day].narrow)
                        .accessibilityLabel(Self.weekdays[day].full)
                        .tag(day)
                }
            }
            .pickerStyle(.segmented)

            Slider(
                value: Binding(
                    get: { Double(store.displayMinutes) },
                    set: { store.setFixedTime(day: store.displayDay, minutes: Int($0)) }
                ),
                in: 0...Double(MapTime.maxMinutes),
                step: Double(MapTime.stepMinutes)
            )
            .accessibilityLabel("layers.time.title")
        }
    }

    /// The locale's weekday names, Monday first.
    private static var weekdays: [(narrow: String, full: String)] {
        let calendar = Calendar.current
        let symbols = Array(zip(calendar.veryShortStandaloneWeekdaySymbols, calendar.standaloneWeekdaySymbols))
        return Array(symbols[1...] + symbols[..<1]).map { ($0.0, $0.1) }
    }
}
