import SwiftUI

extension Color {
    /// A CSS colour from the data (a line's or a mode's), or `fallback` when it doesn't parse.
    init(css: String?, fallback: Color = .gray) {
        if let css, let parsed = CSSColor(css.hasPrefix("#") || css.contains("(") ? css : "#\(css)") {
            self.init(uiColor: UIColor(css: parsed))
        } else {
            self = fallback
        }
    }
}

/// A transit line's name on its colour, as the Transit feature's `RouteBullet` until that is ported: a circle for
/// one or two characters, else a pill.
struct RouteBadge: View {
    let label: String
    let color: String?
    let textColor: String?

    var body: some View {
        Text(verbatim: label)
            .font(.caption2.weight(.bold))
            .lineLimit(1)
            .foregroundStyle(Color(css: textColor, fallback: .white))
            .padding(.horizontal, label.count <= 2 ? 0 : 5)
            .frame(minWidth: 18, minHeight: 18)
            .frame(maxWidth: 160)
            .fixedSize(horizontal: true, vertical: false)
            .background(Color(css: color, fallback: Color(css: TravelModeColors.color("transit"))),
                        in: .rect(cornerRadius: 9, style: .continuous))
    }
}

/// The line under a trip, as `TripMeta.vue`: the direction (or the trip's type) after its icon, then the type,
/// distance and cost.
struct TripMeta: View {
    let trip: TripOption
    var showsDistance = false
    var showsType = true

    @Environment(\.locale) private var locale

    var body: some View {
        let type = trip.tripType
        let direction = Self.direction(trip)
        HStack(spacing: 4) {
            LucideGlyph(name: TravelModeIcons.tripTypeIcon(trip.typeSegments), size: 12)
                .foregroundStyle(Color(css: TravelModeColors.color(type.iconMode)))
            if let direction {
                Text(verbatim: direction).font(.caption.weight(.semibold)).foregroundStyle(.primary)
            } else if showsType {
                Text(LocalizedStringKey(type.labelKey)).font(.caption2.weight(.semibold)).foregroundStyle(.primary)
            }
            Text(verbatim: details(type: type, hasDirection: direction != nil)).font(.caption2).foregroundStyle(.secondary)
        }
        .lineLimit(1)
    }

    private func details(type: TripType, hasDirection: Bool) -> String {
        var parts: [String] = []
        if hasDirection && type.key != "transit" && showsType { parts.append(String(localized: String.LocalizationValue(type.labelKey))) }
        if showsDistance { parts.append(DistanceFormat.format(meters: trip.totalDistance, units: AppStore.shared.unitSystem, locale: locale)) }
        if let cost = trip.cost, cost.amount > 0 {
            parts.append(cost.amount.formatted(.currency(code: cost.currency.nilIfEmpty ?? "USD").locale(locale)))
        }
        return parts.isEmpty ? "" : (hasDirection || showsType ? " · " : "") + parts.joined(separator: " · ")
    }

    /// The first transit leg's direction: its label, else "toward" its headsign.
    static func direction(_ trip: TripOption) -> String? {
        guard let leg = trip.segments.first(where: { $0.mode == "transit" && ($0.directionLabel?.isEmpty == false || $0.headsign?.isEmpty == false) })
        else { return nil }
        if let label = leg.directionLabel?.nilIfEmpty { return label }
        return t("directions.toward", ["headsign": leg.headsign ?? ""])
    }
}

/// A duration with its unit smaller, as `formatDurationParts` renders.
struct DurationText: View {
    let seconds: Double
    var valueFont: Font = .body.weight(.semibold)
    var unitFont: Font = .caption

    var body: some View {
        HStack(alignment: .firstTextBaseline, spacing: 2) {
            ForEach(Array(DurationFormat.parts(seconds).enumerated()), id: \.offset) { _, part in
                Text(part.value, format: .number).font(valueFont)
                Text(verbatim: part.unit).font(unitFont)
            }
        }
        .monospacedDigit()
        .contentTransition(.numericText(value: seconds))
    }
}
