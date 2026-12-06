import SwiftUI

/// Live bike-share dock counts, as `PlaceBikeshare.vue`: three columns in a grouped section, then the status line.
struct PlaceBikeshare: View {
    let status: BikeshareStatus

    private struct Stat: Identifiable {
        var id: String
        var icon: String
        var count: Int
        var label: String
        /// Available vehicles take the accent; docks stay muted.
        var accent: Bool
    }

    var body: some View {
        PlaceSection {
            HStack(alignment: .top, spacing: 0) {
                ForEach(stats) { stat in
                    VStack(spacing: 4) {
                        Image(systemName: stat.icon)
                            .font(.subheadline.weight(.semibold))
                            .foregroundStyle(stat.accent ? AnyShapeStyle(.tint) : AnyShapeStyle(.secondary))
                        Text(stat.count, format: .number)
                            .font(.largeTitle.bold())
                            .fontDesign(.rounded)
                            .foregroundStyle(stat.count == 0 ? .secondary : .primary)
                            .contentTransition(.numericText(value: Double(stat.count)))
                        Text(verbatim: stat.label)
                            .font(.caption)
                            .foregroundStyle(.secondary)
                    }
                    .frame(maxWidth: .infinity)
                    .accessibilityElement(children: .combine)
                }
            }
            .padding(.vertical, 6)
            .animation(.smooth, value: status)
            footer
        }
    }

    private var stats: [Stat] {
        let s = status
        var stats: [Stat] = []
        if s.scootersAvailable > 0 && s.bikesAvailable + s.ebikesAvailable == 0 {
            stats.append(Stat(id: "scooters", icon: "scooter", count: s.scootersAvailable,
                              label: Self.caption("scooters", count: s.scootersAvailable), accent: true))
        } else {
            stats.append(Stat(id: "bikes", icon: "bicycle", count: s.bikesAvailable,
                              label: Self.caption("bikes", count: s.bikesAvailable), accent: true))
            if s.ebikesAvailable > 0 {
                stats.append(Stat(id: "ebikes", icon: "bolt.fill", count: s.ebikesAvailable,
                                  label: Self.caption("ebikes", count: s.ebikesAvailable), accent: true))
            }
        }
        stats.append(Stat(id: "docks", icon: "parkingsign", count: s.docksAvailable,
                          label: Self.caption("docks", count: s.docksAvailable), accent: false))
        return stats
    }

    /// The count's caption, singular only for one, as the web's two-form `Bike | Bikes` picks.
    private static func caption(_ name: String, count: Int) -> String {
        Bundle.main.localizedString(forKey: "place.bikeshare.\(name).\(count == 1 ? "one" : "other")", value: nil, table: nil)
    }

    private var warning: LocalizedStringKey? {
        switch (status.isRenting, status.isReturning) {
        case (false, false): "place.bikeshare.outOfService"
        case (false, true): "place.bikeshare.notRenting"
        case (true, false): "place.bikeshare.noOpenDocks"
        case (true, true): nil
        }
    }

    private var network: String? { status.systemName?.nilIfEmpty ?? status.operator?.nilIfEmpty }

    private var reported: Date? {
        status.lastReported.flatMap { try? Date($0, strategy: .iso8601) }
            ?? status.lastReported.flatMap { ISO8601DateFormatter.fractional.date(from: $0) }
    }

    @ViewBuilder
    private var footer: some View {
        if warning != nil || reported != nil || network != nil {
            VStack(alignment: .leading, spacing: 8) {
                SwiftUI.TimelineView(.everyMinute) { context in
                    HStack(spacing: 6) {
                        if let warning {
                            HStack(spacing: 6) {
                                Image(systemName: "exclamationmark.triangle.fill")
                                Text(warning).fontWeight(.medium)
                            }
                            .foregroundStyle(.red)
                        }
                        if let reported {
                            if warning != nil { dot }
                            Text("place.bikeshare.updated \(TimeAgo.format(reported, now: context.date))")
                        }
                        if let network {
                            if warning != nil || reported != nil { dot }
                            Text(verbatim: network).lineLimit(1)
                        }
                    }
                }
                .font(.footnote)
                .foregroundStyle(.secondary)
                .frame(minHeight: 32)
            }
        }
    }

    private var dot: some View {
        Text(verbatim: "·").accessibilityHidden(true)
    }
}

private extension ISO8601DateFormatter {
    static let fractional: ISO8601DateFormatter = {
        let formatter = ISO8601DateFormatter()
        formatter.formatOptions = [.withInternetDateTime, .withFractionalSeconds]
        return formatter
    }()
}
