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
                HStack(spacing: 6) {
                    if let ride {
                        HStack(spacing: 2) {
                            ForEach(Array(ride.legs.enumerated()), id: \.offset) { _, leg in
                                RouteBullet(label: leg.line.name, color: leg.line.color, textColor: leg.line.textColor)
                            }
                        }
                    }
                    Text(verbatim: title)
                        .font(.subheadline)
                        .foregroundStyle(.secondary)
                        .lineLimit(1)
                }
                Text(verbatim: detail).font(.caption).foregroundStyle(.secondary).monospacedDigit()
            }
            .padding(.vertical, 6)
            Spacer(minLength: 0)
        }
        .frame(minHeight: 44)
        .accessibilityElement(children: .ignore)
        .accessibilityLabel(Text(verbatim: [ride?.label ?? flight?.label ?? title, detail].joined(separator: ", ")))
    }

    private var ride: TimelineRide? { TimelineRide(segment) }

    private var flight: TimelineFlight? { TimelineFlight(segment) }

    private var isFlight: Bool { TimelineSegmentMode(segment.mode) == .flight }

    private var distance: String { TimelineDays.formatDistance(segment.distance, units: units) }

    private var title: String {
        ride?.stations ?? flight?.stations ?? t("timeline.modes.\(TimelineSegmentMode(segment.mode).rawValue)", ["distance": distance])
    }

    private var detail: String {
        guard let start = ISODate.parse(segment.startTime) else { return "" }
        let time = "\(TimelineDays.startLabel(start, dayKey: dayKey)) · \(TimelineFormat.duration(segment.duration))"
        return ride == nil && !isFlight ? time : "\(time) · \(distance)"
    }
}

/// `formatDurationCompact` with the app's unit words.
enum TimelineFormat {
    static func duration(_ seconds: Double) -> String {
        DurationFormat.compact(seconds, units: .localized, lessThanMinute: t("timeline.lessThanMinute"))
    }
}
