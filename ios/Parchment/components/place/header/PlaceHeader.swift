import CoreLocation
import ParchmentKit
import SwiftUI

/// Under the name in the sheet's title: category · distance, the open status and the description, as
/// `PlaceHeader.vue` holds them and a Maps place card lays them out.
struct PlaceHeader: View {
    @Environment(Router.self) private var router
    let place: Place

    @Environment(\.locale) private var locale
    @State private var isDescriptionExpanded = false
    @State private var descriptionHeight: CGFloat = 0

    @Environment(MapStore.self) private var map

    private static let geometryTypes: Set = ["Point", "LineString", "Polygon", "MultiPolygon", "Line", "Area", "poi"]
    private static let descriptionClampHeight: CGFloat = 128

    var body: some View {
        VStack(alignment: .leading, spacing: 2) {
            subtitle
            openStatus
            description.padding(.top, 6)
        }
    }

    /// The name, else the type, for the sheet's title.
    static func title(_ place: Place) -> String {
        place.name?.value.nilIfEmpty ?? type(place) ?? ""
    }

    static func type(_ place: Place) -> String? {
        guard let type = place.placeType?.value, !type.isEmpty, !geometryTypes.contains(type) else { return nil }
        return type
    }

    // MARK: Category · distance

    /// The type shows only beside a real name; an unnamed place already uses it as its title.
    private var placeType: String? { place.name?.value.nilIfEmpty == nil ? nil : Self.type(place) }

    @ViewBuilder
    private var subtitle: some View {
        if placeType != nil || distance != nil {
            HStack(spacing: 4) {
                if let placeType { categoryButton(placeType) }
                if placeType != nil, distance != nil { Text(verbatim: "·") }
                if let distance { Text(verbatim: distance) }
            }
            .font(.subheadline)
            .foregroundStyle(.secondary)
        }
    }

    @ViewBuilder
    private func categoryButton(_ type: String) -> some View {
        if let presetId = place.icon?.presetId {
            Button {
                router.push(.searchResults(SearchQuery(
                    categoryId: presetId, categoryName: type, categoryIconCategory: place.icon?.category
                )))
            } label: { Text(type) }
            .buttonStyle(.plain)
        } else {
            Text(type)
        }
    }

    private var distance: String? {
        guard let user = map.engine?.userLocation, let center = place.geometry?.value.center else { return nil }
        let meters = CLLocation(latitude: user.lat, longitude: user.lng).distance(from: CLLocation(latitude: center.lat, longitude: center.lng))
        return DistanceFormat.format(meters: meters, units: AppStore.shared.unitSystem, locale: locale)
    }

    // MARK: Status

    @ViewBuilder
    private var openStatus: some View {
        if let status = PlaceHours.resolve(place.openingHours?.value, timezone: place.timezone) {
            let text = PlaceHours.describe(status, locale: locale)
            let permanentlyClosed = status.state == .permanentlyClosed
            VStack(alignment: .leading, spacing: 2) {
                (Text(text.text)
                    .fontWeight(.semibold)
                    .foregroundStyle(permanentlyClosed ? Color.secondary : status.isOpen ? .green : .red)
                 + Text(verbatim: text.detail.map { " · \($0)" } ?? "")
                    .foregroundStyle(.secondary))
                    .font(.subheadline)
                if !permanentlyClosed, let notice = PlaceHours.timezoneDifference(place.timezone, locale: locale) {
                    Text(verbatim: t("place.hours.localTimeNotice", ["time": notice.localTime, "zone": notice.label]))
                        .font(.footnote)
                        .foregroundStyle(.secondary)
                }
            }
        }
    }

    // MARK: Description

    @ViewBuilder
    private var description: some View {
        if let text = place.description?.value.nilIfEmpty {
            let clamps = descriptionHeight > Self.descriptionClampHeight
            VStack(alignment: .leading, spacing: 8) {
                Text(text)
                    .font(.subheadline)
                    .foregroundStyle(.secondary)
                    .lineLimit(clamps && !isDescriptionExpanded ? 5 : nil)
                    .mask {
                        LinearGradient(stops: [.init(color: .black, location: 0.7), .init(color: clamps && !isDescriptionExpanded ? .clear : .black, location: 1)],
                                       startPoint: .top, endPoint: .bottom)
                    }
                    .background {
                        Text(text)
                            .font(.subheadline)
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
                            .font(.footnote)
                    }
                    .buttonStyle(.plain)
                    .foregroundStyle(.tint)
                }
            }
        }
    }
}

/// The name as the card's heading, wrapping before Back, which sits on its first line beside the sheet's Close as a
/// Maps place card's buttons do.
struct PlaceTitleRow<Leading: View>: View {
    let title: String
    var subtitle: String?
    @ViewBuilder var leading: Leading

    @Environment(\.dynamicTypeSize) private var typeSize
    @Environment(Router.self) private var router
    @Environment(\.isInPagePane) private var inPane
    @Environment(\.layoutMode) private var layout
    @Environment(MapStore.self) private var map

    var body: some View {
        HStack(alignment: .top, spacing: 8) {
            HStack(alignment: .firstTextBaseline, spacing: 12) {
                leading
                VStack(alignment: .leading, spacing: 2) {
                    Text(verbatim: title)
                        .font(.title2.bold())
                        .lineLimit(subtitle == nil ? (typeSize.isAccessibilitySize ? 4 : 2) : 1)
                        .accessibilityAddTraits(.isHeader)
                    if let subtitle {
                        Text(verbatim: subtitle).font(.subheadline).foregroundStyle(.secondary).lineLimit(1)
                    }
                }
            }
            .frame(maxWidth: .infinity, alignment: .leading)
            if router.canGoBack {
                if inPane {
                    Button("general.back", systemImage: "chevron.backward") { router.back() }
                        .labelStyle(.iconOnly)
                        .glyphButton(width: PaneBar.itemSize, filled: true)
                } else {
                    Button { router.back() } label: {
                        Image(systemName: "chevron.backward").scaledFont(17, weight: .medium, relativeTo: .body, cap: .xxxLarge)
                    }
                    .glassCircleButton()
                    .padding(.vertical, -Self.overhang)
                    .accessibilityLabel(Text("general.back"))
                }
            }
            // On iPhone Duo's cover Close stands in the status column instead.
            if inPane {
                Button("general.close", systemImage: "xmark", role: .close) { router.home() }
                    .labelStyle(.iconOnly)
                    .help(Text("general.close"))
                    .glyphButton(width: PaneBar.itemSize, filled: true)
            } else if column == nil {
                CloseButton { router.home() }
                    .padding(.vertical, -Self.overhang)
            }
        }
        .padding(.top, Self.overhang)
        .preference(key: PaneOwnsHeaderKey.self, value: inPane)
    }

    /// iPhone Duo's cover: the panel puts Close in the status column instead (`ColumnCloseButton`).
    private var column: ControlColumn? { layout == .phone ? map.controlColumn : nil }

    /// How far the 44-point buttons reach past a one-line name, so they centre on it without padding the row below it.
    private static var overhang: CGFloat { 8 }
}

extension PlaceTitleRow where Leading == EmptyView {
    init(title: String) {
        self.init(title: title) { EmptyView() }
    }
}

/// Close for a sheet's own header on iPhone Duo's cover, centred in the status column beside the sheet and below the
/// status region. Drawn over the sheet rather than in its pinned header, whose scroll edge would grow to cover it.
struct ColumnCloseButton: ViewModifier {
    @Environment(\.layoutMode) private var layout
    @Environment(MapStore.self) private var map
    @Environment(Router.self) private var router
    /// How far the header's buttons sit from the sheet's top.
    var headerTop: CGFloat
    @State private var top: CGFloat = 0

    func body(content: Content) -> some View {
        content
            .overlay(alignment: .topTrailing) {
                if layout == .phone, let column = map.controlColumn {
                    CloseButton { router.home() }
                        .offset(x: column.width / 2 + CloseButton.size / 2,
                                y: max(headerTop, map.topInset + column.top + 8 - top))
                }
            }
            .onGeometryChange(for: CGFloat.self) { $0.frame(in: .global).minY } action: { top = $0 }
    }
}
