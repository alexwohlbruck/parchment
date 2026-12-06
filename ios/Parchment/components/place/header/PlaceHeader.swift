import CoreLocation
import SwiftUI

/// The category line, name, open status and description, as `PlaceHeader.vue`.
struct PlaceHeader: View {
    let place: Place
    /// Room kept clear at the trailing end of the first rows, for the sheet's controls.
    var trailingInset: CGFloat = 0

    @Environment(\.colorScheme) private var colorScheme
    @Environment(\.locale) private var locale
    @State private var isDescriptionExpanded = false
    @State private var descriptionHeight: CGFloat = 0

    private let palette = CategoryPaletteStore.shared
    private let map = MapStore.shared

    private static let geometryTypes: Set = ["Point", "LineString", "Polygon", "MultiPolygon", "Line", "Area", "poi"]
    private static let descriptionClampHeight: CGFloat = 128

    var body: some View {
        VStack(alignment: .leading, spacing: 8) {
            categoryLine.padding(.trailing, trailingInset)
            nameRow.padding(.trailing, trailingInset)
            openStatus
            description
        }
    }

    // MARK: Category line

    private var name: String? { place.name?.value.nilIfEmpty }

    private var placeType: String? {
        guard let type = place.placeType?.value, !type.isEmpty, !Self.geometryTypes.contains(type) else { return nil }
        return type
    }

    @ViewBuilder
    private var categoryLine: some View {
        let showsType = placeType != nil
        let rating = place.ratings?.rating.value
        if showsType || rating != nil {
            HStack(spacing: 6) {
                if showsType { categoryButton }
                if let rating {
                    if showsType {
                        Circle().fill(.secondary.opacity(0.5)).frame(width: 2, height: 2)
                    }
                    ratingLabel(rating)
                }
            }
        }
    }

    @ViewBuilder
    private var categoryButton: some View {
        let label = HStack(spacing: 6) {
            PlaceCategoryIcon(place: place)
            Text(placeType ?? "")
                .font(.system(size: 12, weight: .semibold))
                .foregroundStyle(categoryColor)
        }
        if let presetId = place.icon?.presetId, let placeType {
            Button {
                Router.shared.push(.searchResults(SearchQuery(
                    categoryId: presetId, categoryName: placeType, categoryIconCategory: place.icon?.category
                )))
            } label: { label }
            .buttonStyle(.plain)
        } else {
            label
        }
    }

    private var categoryColor: Color {
        let css = palette.color(place.icon?.category, dark: colorScheme == .dark)
        return CSSColor(css).map { Color(uiColor: UIColor(css: $0)) } ?? .secondary
    }

    private func ratingLabel(_ rating: Double) -> some View {
        HStack(spacing: 4) {
            Image(systemName: "star.fill")
                .font(.system(size: 10))
                .foregroundStyle(Color(uiColor: PaletteHue.amber.shade(400)))
            Text((rating * 5).formatted(.number.precision(.fractionLength(1)).locale(locale)))
            if let count = place.ratings?.reviewCount?.value, count > 0 {
                Text(verbatim: "· \(Int(count).formatted(.number.grouping(.automatic).locale(locale)))")
            }
        }
        .font(.system(size: 12))
        .foregroundStyle(.secondary)
    }

    // MARK: Name

    private var nameRow: some View {
        HStack(spacing: 12) {
            if let logo = PlaceDetails.logo(place).flatMap({ URL(string: $0.url) }) {
                PlaceLogo(url: logo)
            }
            Text(name ?? placeType ?? "")
                .font(.system(size: 28, design: .serif))
                .lineSpacing(-2)
                .lineLimit(2)
                .accessibilityAddTraits(.isHeader)
                .frame(maxWidth: .infinity, alignment: .leading)
        }
    }

    // MARK: Status

    @ViewBuilder
    private var openStatus: some View {
        if let status = PlaceHours.resolve(place.openingHours?.value, timezone: place.timezone) {
            let text = PlaceHours.describe(status, locale: locale)
            let permanentlyClosed = status.state == .permanentlyClosed
            VStack(alignment: .leading, spacing: 4) {
                HStack(spacing: 6) {
                    if !permanentlyClosed { StatusDot(isOpen: status.isOpen) }
                    (Text(text.text)
                        .fontWeight(.medium)
                        .foregroundStyle(permanentlyClosed ? Color.secondary : status.isOpen ? Self.openText : Self.closedText)
                     + Text(verbatim: details(text.detail))
                        .foregroundStyle(.secondary))
                        .font(.system(size: 14))
                }
                if !permanentlyClosed, let notice = PlaceHours.timezoneDifference(place.timezone, locale: locale) {
                    Text("place.hours.localTimeNotice \(notice.localTime) \(notice.label)")
                        .font(.system(size: 12))
                        .foregroundStyle(.secondary)
                }
            }
        }
    }

    private func details(_ detail: String?) -> String {
        [detail, distance].compactMap { $0 }.map { " · \($0)" }.joined()
    }

    private var distance: String? {
        guard let user = map.engine?.userLocation, let center = place.geometry?.value.center else { return nil }
        let meters = CLLocation(latitude: user.lat, longitude: user.lng).distance(from: CLLocation(latitude: center.lat, longitude: center.lng))
        let text = DistanceFormat.format(meters: meters, units: AppStore.shared.unitSystem, locale: locale)
        return String(localized: "place.hours.distanceAway \(text)")
    }

    static let openText = Color(uiColor: PaletteHue.forest.shade(600))
    static let closedText = Color(uiColor: PaletteHue.coral.shade(500))

    // MARK: Description

    @ViewBuilder
    private var description: some View {
        if let text = place.description?.value.nilIfEmpty {
            let clamps = descriptionHeight > Self.descriptionClampHeight
            VStack(alignment: .leading, spacing: 8) {
                Text(text)
                    .font(.system(size: 14))
                    .lineSpacing(4)
                    .foregroundStyle(.secondary)
                    .lineLimit(clamps && !isDescriptionExpanded ? 5 : nil)
                    .mask {
                        LinearGradient(stops: [.init(color: .black, location: 0.7), .init(color: clamps && !isDescriptionExpanded ? .clear : .black, location: 1)],
                                       startPoint: .top, endPoint: .bottom)
                    }
                    .background {
                        Text(text)
                            .font(.system(size: 14))
                            .lineSpacing(4)
                            .fixedSize(horizontal: false, vertical: true)
                            .hidden()
                            .onGeometryChange(for: CGFloat.self) { $0.size.height } action: { descriptionHeight = $0 }
                    }
                if clamps {
                    Button {
                        withAnimation(.smooth) { isDescriptionExpanded.toggle() }
                    } label: {
                        Label(isDescriptionExpanded ? "place.header.showLess" : "place.header.showMore",
                              systemImage: isDescriptionExpanded ? "chevron.up" : "chevron.down")
                            .font(.system(size: 12))
                    }
                    .buttonStyle(.plain)
                    .foregroundStyle(.tint)
                }
            }
        }
    }
}

/// A 7-point status dot with a soft halo.
private struct StatusDot: View {
    let isOpen: Bool

    var body: some View {
        let color = Color(uiColor: isOpen ? PaletteHue.forest.shade(500) : PaletteHue.coral.shade(500))
        Circle()
            .fill(color)
            .frame(width: 7, height: 7)
            .padding(3)
            .background(color.opacity(0.18), in: Circle())
            .padding(-3)
    }
}

/// The brand logo tile: hidden when it fails, faded in when it loads.
private struct PlaceLogo: View {
    let url: URL

    @Environment(\.displayScale) private var displayScale
    @State private var failed = false

    var body: some View {
        if !failed {
            RemoteImage(url: url) { phase in
                ZStack {
                    switch phase {
                    case .loading:
                        Color(.secondarySystemFill).shimmering()
                    case .success(let image):
                        Color.white
                        image.resizable().scaledToFit().transition(.opacity.animation(.easeOut(duration: 0.2)))
                    case .failure:
                        Color.clear.onAppear { failed = true }
                    }
                }
            }
            .frame(width: 48, height: 48)
            .clipShape(RoundedRectangle(cornerRadius: 8, style: .continuous))
            .overlay(RoundedRectangle(cornerRadius: 8, style: .continuous).strokeBorder(.separator, lineWidth: 1 / displayScale))
        }
    }
}

extension String {
    var nilIfEmpty: String? { isEmpty ? nil : self }
}
