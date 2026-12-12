import Charts
import ParchmentKit
import SwiftUI

/// `DailyDistanceChart.vue`: a bar per day of the window, the selected range in the tint, tapped to pick a day.
struct DailyDistanceChart: View {
    let stats: [LocationHistoryDailyStats]
    let range: TimelineRange
    let units: UnitSystem
    var onPick: (Date) -> Void

    @State private var selection: Date?

    private struct Bar: Identifiable {
        var date: Date
        var distance: Double
        var height: Double
        var inRange: Bool
        var id: Date { date }
    }

    private var bars: [Bar] {
        let longest = stats.map(\.distance).max() ?? 0
        let today = Calendar.current.startOfDay(for: .now)
        return stats.compactMap { stat in
            guard let date = TimelineRanges.date(dayKey: stat.date), date <= today else { return nil }
            return Bar(date: date, distance: stat.distance, height: TimelineDays.barHeight(stat.distance, max: longest),
                       inRange: date >= Calendar.current.startOfDay(for: range.start) && date <= range.end)
        }
    }

    var body: some View {
        let bars = bars
        Chart(bars) { bar in
            BarMark(x: .value("day", bar.date, unit: .day), y: .value("distance", bar.height), width: .ratio(0.7))
                .clipShape(.rect(cornerRadius: 2))
                .foregroundStyle(bar.inRange ? AnyShapeStyle(.tint) : AnyShapeStyle(.tint.opacity(0.2)))
                .accessibilityLabel(Text(verbatim: bar.date.formatted(.dateTime.weekday(.abbreviated).month(.abbreviated).day())))
                .accessibilityValue(Text(verbatim: TimelineDays.formatDistance(bar.distance, units: units)))
        }
        .chartYScale(domain: 0...1)
        .chartYAxis(.hidden)
        .chartXAxis {
            AxisMarks(values: bars.map(\.date).filter { Calendar.current.component(.day, from: $0) == 1 }) { _ in
                AxisValueLabel(format: .dateTime.month(.abbreviated), centered: false)
            }
        }
        .chartXSelection(value: $selection)
        .frame(height: 56)
        .onChange(of: selection) { _, date in
            guard let date else { return }
            selection = nil
            onPick(date)
        }
    }
}
