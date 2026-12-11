import ParchmentKit
import SwiftUI

/// `TimelineRangeNav.vue`: previous, the range's label (which opens a calendar), next.
struct TimelineRangeBar: View {
    let range: TimelineRange
    var onShift: (Int) -> Void
    var onPickDay: (Date) -> Void

    @State private var picking = false
    @State private var picked = Date.now

    var body: some View {
        HStack(spacing: 4) {
            Button { onShift(-1) } label: {
                Image(systemName: "chevron.left").frame(width: 44, height: 44)
            }
            .accessibilityLabel(Text("timeline.previous"))
            Button {
                picked = range.start
                picking = true
            } label: {
                Text(verbatim: TimelineDays.rangeLabel(range))
                    .font(.headline)
                    .monospacedDigit()
                    .lineLimit(1)
                    .frame(maxWidth: .infinity, minHeight: 44)
                    .contentTransition(.numericText())
            }
            .foregroundStyle(.primary)
            Button { onShift(1) } label: {
                Image(systemName: "chevron.right").frame(width: 44, height: 44)
            }
            .accessibilityLabel(Text("timeline.next"))
        }
        .buttonStyle(.borderless)
        .font(.body.weight(.semibold))
        .sheet(isPresented: $picking) {
            DatePicker(selection: $picked, displayedComponents: .date) { EmptyView() }
                .datePickerStyle(.graphical)
                .labelsHidden()
                .padding(.horizontal)
                .presentationDetents([.medium])
                .onChange(of: picked) { _, day in
                    picking = false
                    onPickDay(day)
                }
        }
    }
}

/// Health's D / W / M control: Today, This week, This month; none selected after a shift.
struct TimelinePresetPicker: View {
    let selected: TimelinePreset?
    var onSelect: (TimelinePreset) -> Void

    var body: some View {
        Picker("timeline.title", selection: Binding(get: { selected }, set: { if let preset = $0 { onSelect(preset) } })) {
            ForEach(TimelinePreset.allCases, id: \.self) { preset in
                Text(LocalizedStringKey(preset.titleKey)).tag(Optional(preset))
            }
        }
        .pickerStyle(.segmented)
        .labelsHidden()
    }
}

/// The range's totals: places, distance and time moving, in one card of three columns, or three rows at accessibility
/// text sizes so the labels don't break mid-word.
struct TimelineTotals: View {
    let summary: TimelineSummary
    let units: UnitSystem

    @Environment(\.dynamicTypeSize) private var typeSize

    var body: some View {
        let stacked = typeSize.isAccessibilitySize
        let layout = stacked ? AnyLayout(VStackLayout(alignment: .leading, spacing: 8)) : AnyLayout(HStackLayout(spacing: 0))
        layout {
            column("timeline.stats.places", value: summary.places.formatted(), stacked: stacked)
            column("timeline.stats.distance", value: TimelineDays.formatDistance(summary.distance, units: units), stacked: stacked)
            column("timeline.stats.moving", value: TimelineFormat.duration(summary.moving), stacked: stacked)
        }
        .padding(.vertical, 12)
        .padding(.horizontal, stacked ? 16 : 0)
        .insetCard()
    }

    private func column(_ label: LocalizedStringKey, value: String, stacked: Bool) -> some View {
        VStack(alignment: stacked ? .leading : .center, spacing: 2) {
            Text(label).font(.caption).foregroundStyle(.secondary)
            Text(verbatim: value)
                .font(.title3.weight(.semibold))
                .monospacedDigit()
                .contentTransition(.numericText())
        }
        .frame(maxWidth: .infinity, alignment: stacked ? .leading : .center)
        .accessibilityElement(children: .combine)
    }
}
