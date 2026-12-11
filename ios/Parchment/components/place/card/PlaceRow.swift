import SwiftUI
import ParchmentKit

/// A place as a list row, the native form of `PlaceCard.vue`'s `row` variant at size `sm`: its icon, name, rating
/// and detail lines. Tapping opens the place, seeded with the record in hand. Lists group the rows themselves.
struct PlaceRow: View {
    let place: Place
    var density: Density = .rich
    /// Where tapping goes; a related place's own route by default.
    var route: AppRoute?

    @Environment(\.colorScheme) private var colorScheme
    @Environment(\.locale) private var locale

    private let palette = CategoryPaletteStore.shared

    var body: some View {
        let display = PlaceDisplay(place, locale: locale)
        let lines = Lines(display, density: density)
        let destination = route ?? RelatedPlaces.route(place.id)
        Button {
            SheetZoom.shared.push(destination, from: Self.zoomID(place))
            PlaceService.shared.open(place, route: destination)
        } label: {
            HStack(alignment: lines.count > 1 ? .top : .center, spacing: 12) {
                icon(display)
                    .padding(.top, lines.count > 1 ? 2 : 0)
                VStack(alignment: .leading, spacing: 2) {
                    HStack(spacing: 8) {
                        Text(verbatim: display.title)
                            .font(.body.weight(.semibold))
                            .foregroundStyle(.primary)
                            .lineLimit(1)
                        Spacer(minLength: 0)
                        if lines.rating, let rating = display.rating { ratingLabel(rating, count: display.reviewCount) }
                    }
                    details(display, lines)
                }
                .frame(maxWidth: .infinity, alignment: .leading)
            }
            .frame(minHeight: 44)
            .contentShape(.rect)
        }
        .buttonStyle(PressedRowStyle())
        .pushZoomSource(Self.zoomID(place))
    }

    /// A transit line with a short name wears its bullet, curated at the result's point.
    @ViewBuilder
    private func icon(_ display: PlaceDisplay) -> some View {
        if let line = place.transitLine, line.shortName?.isEmpty == false {
            StationRouteBullet(routeId: line.routeId, shortName: line.shortName, longName: line.longName, color: line.color,
                               textColor: line.textColor, routeType: RouteType.Value(gtfs: line.routeType),
                               at: place.geometry?.value.center, size: .md)
                .frame(minWidth: ItemIcon.Size.sm.tile)
        } else {
            ItemIcon(display.icon, iconPack: display.iconPack, size: .sm, variant: .solid,
                     customColor: palette.color(display.category, dark: colorScheme == .dark), shape: .circle, imageURL: display.imageURL)
        }
    }

    private static func zoomID(_ place: Place) -> String { "place-row:\(place.id)" }

    @ViewBuilder
    private func details(_ display: PlaceDisplay, _ lines: Lines) -> some View {
        Group {
            if lines.primary, let text = display.placeType ?? display.address ?? display.summary {
                Text(verbatim: text).lineLimit(1)
            }
            if lines.typeAndHours {
                HStack(spacing: 8) {
                    if let type = display.placeType { Text(verbatim: type) }
                    if display.openState != nil || display.hoursText != nil { hours(display) }
                }
            }
            if lines.summary, let summary = display.summary { Text(verbatim: summary) }
            if lines.address, let address = display.address { glyphLine("MapPin", address).lineLimit(1) }
            if lines.phone, let phone = display.phone { glyphLine("Phone", phone) }
        }
        .font(.subheadline)
        .foregroundStyle(.secondary)
    }

    private func hours(_ display: PlaceDisplay) -> some View {
        let text = display.hoursText ?? String(localized: display.openState == .open ? "place.listItem.openNow" : "place.hours.closed")
        let color: Color = switch display.openState {
        case .open: .green
        case .closed: .red
        case nil: .secondary
        }
        return glyphLine("Clock", text, spacing: 4).foregroundStyle(color).lineLimit(1)
    }

    private func glyphLine(_ icon: String, _ text: String, spacing: CGFloat = 6) -> some View {
        HStack(spacing: spacing) {
            LucideGlyph(name: icon, size: 13)
            Text(verbatim: text)
        }
    }

    private func ratingLabel(_ rating: Double, count: Double?) -> some View {
        HStack(spacing: 4) {
            Image(systemName: "star.fill")
                .font(.caption2)
                .foregroundStyle(.orange)
            Text(rating.formatted(.number.precision(.fractionLength(1)).locale(locale)))
                .font(.subheadline.weight(.medium))
            if let count, count > 0 {
                Text(verbatim: "(\(Int(count).formatted(.number.locale(locale))))")
                    .font(.subheadline)
                    .foregroundStyle(.secondary)
            }
        }
        .fixedSize()
    }
}

extension PlaceRow {
    /// How much detail to show: one best line, the type, hours and address, or everything the record has.
    nonisolated enum Density {
        case compact, `default`, rich
    }

    /// The detail lines a card draws, in order, as the web's computed flags decide them.
    nonisolated struct Lines: Equatable {
        var primary = false
        var typeAndHours = false
        var summary = false
        var address = false
        var phone = false
        var rating = false

        init(_ display: PlaceDisplay, density: Density) {
            let detailed = density != .compact
            let rich = density == .rich
            primary = !detailed && (display.placeType ?? display.address ?? display.summary) != nil
            typeAndHours = detailed && (display.placeType != nil || display.openState != nil || display.hoursText != nil)
            summary = rich && display.summary != nil
            address = detailed && display.address != nil
            phone = rich && display.phone != nil
            rating = rich && display.rating != nil
        }

        var count: Int { [primary, typeAndHours, summary, address, phone].filter { $0 }.count }
    }
}
