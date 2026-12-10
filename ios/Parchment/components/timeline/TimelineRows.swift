import ParchmentKit
import SwiftUI

/// The leading gutter of a Timeline row: a hairline rail down the day, with the row's glyph centred on it.
private struct TimelineRail<Glyph: View>: View {
    @ViewBuilder var glyph: Glyph

    var body: some View {
        VStack(spacing: 3) {
            Rectangle().fill(.separator).frame(width: 1)
            glyph
            Rectangle().fill(.separator).frame(width: 1)
        }
        .frame(width: 20)
        .frame(maxHeight: .infinity)
    }
}

/// `TimelineStopRow.vue`: where the user stopped, and when. Tapping flies the map there.
struct TimelineStopRow: View {
    let stop: LocationHistoryStop
    let dayKey: String
    var onTap: () -> Void

    var body: some View {
        Button(action: onTap) {
            HStack(spacing: 12) {
                TimelineRail {
                    Circle().fill(.tint).frame(width: 10, height: 10)
                }
                VStack(alignment: .leading, spacing: 2) {
                    Text(verbatim: stop.name?.trimmingCharacters(in: .whitespaces).nilIfEmpty ?? t("timeline.unnamedStop"))
                        .font(.body)
                        .lineLimit(1)
                    Text(verbatim: detail).font(.caption).foregroundStyle(.secondary).monospacedDigit()
                }
                .padding(.vertical, 6)
                Spacer(minLength: 0)
            }
            .frame(minHeight: 44)
            .contentShape(.rect)
        }
        .buttonStyle(.plain)
    }

    private var detail: String {
        guard let start = ISODate.parse(stop.startTime), let end = ISODate.parse(stop.endTime) else { return "" }
        let range = "\(TimelineDays.startLabel(start, dayKey: dayKey)) – \(TimelineDays.timeLabel(end))"
        return "\(range) · \(TimelineFormat.duration(stop.duration))"
    }
}

/// `TimelineSegmentRow.vue`: how the user moved between two stops.
struct TimelineSegmentRow: View {
    let segment: LocationHistorySegment
    let dayKey: String
    let units: UnitSystem

    var body: some View {
        HStack(spacing: 12) {
            TimelineRail {
                LucideGlyph(name: TravelModeIcons.modeIcon(segment.mode), size: 14)
                    .foregroundStyle(Color(css: TravelModeColors.color(segment.mode)))
            }
            VStack(alignment: .leading, spacing: 2) {
                Text(verbatim: t("timeline.modes.\(TimelineSegmentMode(segment.mode).rawValue)",
                                 ["distance": TimelineDays.formatDistance(segment.distance, units: units)]))
                    .font(.subheadline)
                    .foregroundStyle(.secondary)
                    .lineLimit(1)
                Text(verbatim: detail).font(.caption).foregroundStyle(.secondary).monospacedDigit()
            }
            .padding(.vertical, 6)
            Spacer(minLength: 0)
        }
        .frame(minHeight: 44)
        .accessibilityElement(children: .combine)
    }

    private var detail: String {
        guard let start = ISODate.parse(segment.startTime) else { return "" }
        return "\(TimelineDays.startLabel(start, dayKey: dayKey)) · \(TimelineFormat.duration(segment.duration))"
    }
}

/// `formatDurationCompact` with the app's unit words.
enum TimelineFormat {
    static func duration(_ seconds: Double) -> String {
        DurationFormat.compact(seconds, units: .localized, lessThanMinute: t("timeline.lessThanMinute"))
    }
}
