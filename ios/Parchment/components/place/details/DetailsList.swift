import SwiftUI

/// Contact, food and amenity cards, as `DetailsList.vue`.
struct DetailsList: View {
    let place: Place
    @Binding var isAddressExpanded: Bool
    @Binding var isHoursExpanded: Bool

    @Environment(\.locale) private var locale

    var body: some View {
        VStack(spacing: 8) {
            if hasContact { PlaceSection { contactRows } }
            if hasFood { PlaceSection { foodRows } }
            if hasAmenities { PlaceSection { amenityRows } }
        }
    }

    // MARK: Values

    private var osmURL: URL? {
        SafeHref.url(place.sources.first { $0.id == "osm" }?.url)
    }

    private var center: Coordinates? { place.geometry?.value.center }
    private var phone: String? { place.contactInfo?.phone?.value.nilIfEmpty }
    private var email: String? { place.contactInfo?.email?.value.nilIfEmpty }
    private var websites: [String] { PlaceDetails.websites(place) }

    private func amenity(_ key: String) -> AmenityValue? { place.amenities[key]?.value }

    private func amenityText(_ key: String) -> String? {
        switch amenity(key) {
        case .string(let value): value.nilIfEmpty
        case .bool(let value): value ? "yes" : "no"
        case .number(let value): String(value)
        case nil: nil
        }
    }

    // MARK: Contact

    private var hasContact: Bool {
        place.address != nil || phone != nil || !websites.isEmpty || email != nil || place.openingHours != nil
    }

    @ViewBuilder
    private var contactRows: some View {
        if let address = place.address?.value { addressRow(address) }
        if let hours = place.openingHours?.value { hoursRow(hours) }
        if let phone {
            DetailRow(icon: "Phone", value: phone, link: URL(string: "tel:\(phone.filter { !$0.isWhitespace })"),
                      actions: copyActions(phone, label: "place.details.phoneNumber"))
        }
        ForEach(websites, id: \.self) { url in
            DetailRow(icon: "Link", value: url, link: SafeHref.url(url), actions: copyActions(url, label: "place.details.website"))
        }
        if let email {
            DetailRow(icon: "Mail", value: email, link: SafeHref.url("mailto:\(email)"),
                      actions: copyActions(email, label: "place.details.emailAddress"))
        }
    }

    private func copyActions(_ value: String, label: String.LocalizationValue, at point: Coordinates? = nil) -> DetailActions {
        DetailActions(copyValue: value, copyMessage: String(localized: "place.osmTags.copiedMessage \(String(localized: label))"),
                      osmURL: DetailActions.osm(osmURL, at: point))
    }

    @ViewBuilder
    private func addressRow(_ address: Address) -> some View {
        let actions = DetailActions(
            copyValue: address.formatted ?? AddressLines.full(address),
            copyMessage: String(localized: "place.details.addressCopied"),
            osmURL: DetailActions.osm(osmURL, at: center)
        )
        if let center {
            DetailDisclosure(icon: "MapPin", subtitle: AddressLines.secondary(address), actions: actions, isExpanded: $isAddressExpanded) {
                Text(AddressLines.display(address)).multilineTextAlignment(.leading)
            } content: {
                VStack(alignment: .leading, spacing: 12) {
                    let coordinates = String(format: "%.6f, %.6f", center.lat, center.lng)
                    DetailRow(icon: "Globe", value: coordinates,
                              actions: copyActions(coordinates, label: "place.details.coordinates", at: center))
                    let plusCode = OpenLocationCode.encode(latitude: center.lat, longitude: center.lng)
                    DetailRow(icon: "Plus", value: plusCode, actions: copyActions(plusCode, label: "place.details.plusCode", at: center))
                }
            }
        } else {
            DetailRow(icon: "MapPin", value: AddressLines.display(address), description: AddressLines.secondary(address), actions: actions)
        }
    }

    @ViewBuilder
    private func hoursRow(_ hours: OpeningHours) -> some View {
        let status = PlaceHours.resolve(hours, timezone: place.timezone)
        let title = status.map { PlaceHours.describe($0, locale: locale).line } ?? PlaceHours.formatRaw(hours)
        let color = status.map { Self.statusColor($0.state) }
        let actions = DetailActions(copyValue: copyHours(hours).nilIfEmpty, copyMessage: String(localized: "place.details.hoursCopied"),
                                    osmURL: osmURL)
        if !hours.regularHours.isEmpty && !hours.isPermanentlyClosed {
            DetailDisclosure(icon: "Clock", subtitle: String(localized: "place.hours.seeHours"), actions: actions, isExpanded: $isHoursExpanded) {
                Text(title).foregroundStyle(color ?? .primary)
            } content: {
                WeekHours(hours: hours, timezone: place.timezone)
            }
        } else if !title.isEmpty {
            DetailRow(icon: "Clock", actions: actions) {
                Text(title).foregroundStyle(color ?? .primary)
            }
        }
    }

    static func statusColor(_ state: OpeningStatus.State) -> Color {
        let hue: PaletteHue = switch state {
        case .open, .open24_7: .forest
        case .opensLater, .temporarilyClosed: .compass
        case .closed, .permanentlyClosed: .coral
        }
        return Color(uiColor: hue.shade(500))
    }

    /// The summary the web copies (`formatOpeningHours`).
    private func copyHours(_ hours: OpeningHours) -> String {
        guard let raw = hours.rawText, !raw.isEmpty else { return "" }
        if hours.isPermanentlyClosed { return String(localized: "place.hours.permanentlyClosed") }
        if hours.isTemporarilyClosed {
            guard let date = hours.nextOpenDate.flatMap(Self.parseDate) else { return String(localized: "place.hours.temporarilyClosed") }
            return String(localized: "place.hours.temporarilyClosedUntil \(date.formatted(date: .numeric, time: .omitted))")
        }
        if hours.isOpen24_7 { return String(localized: "place.hours.open247") }
        return raw.split(separator: ";", omittingEmptySubsequences: false).joined(separator: "\n")
    }

    private static func parseDate(_ text: String) -> Date? {
        (try? Date(text, strategy: .iso8601)) ?? (try? Date(text, strategy: .iso8601.year().month().day()))
    }

    // MARK: Food

    private var cuisines: [String] { PlaceDetails.cuisines(amenityText("cuisine")) ?? [] }
    private var dietChips: [DisplayChip] { place.displayChips.filter { $0.section == "diet" } }
    private var hasFood: Bool { !cuisines.isEmpty || !dietChips.isEmpty }

    @ViewBuilder
    private var foodRows: some View {
        VStack(alignment: .leading, spacing: 8) {
            if !cuisines.isEmpty {
                HStack(alignment: .center, spacing: 12) {
                    LucideGlyph(name: "UtensilsCrossed").foregroundStyle(.secondary)
                    FlowLayout(spacing: 4) {
                        ForEach(cuisines, id: \.self) { cuisine in
                            Text(cuisine)
                                .font(.system(size: 12, weight: .semibold))
                                .foregroundStyle(.tint)
                                .padding(.horizontal, 10)
                                .padding(.vertical, 3)
                                .background(.tint.opacity(0.1), in: Capsule())
                        }
                    }
                }
            }
            if !dietChips.isEmpty {
                FlowLayout(spacing: 6) {
                    ForEach(dietChips, id: \.id) { DisplayChipView(chip: $0) }
                }
                .padding(.leading, cuisines.isEmpty ? 0 : 28)
            }
        }
    }

    // MARK: Amenities

    private var wifi: PlaceDetails.Wifi? {
        let keys = ["internet_access", "internet_access:ssid", "internet_access:fee", "internet_access:password"]
        let tags = Dictionary(uniqueKeysWithValues: keys.compactMap { key in amenityText(key).map { (key, $0) } })
        return PlaceDetails.wifi(tags)
    }

    private var outdoorSeating: Bool { amenityText("outdoor_seating") == "yes" }
    private var wheelchair: String? { amenityText("wheelchair") }
    private var smoking: String? { amenityText("smoking") }
    private var toilets: String? { amenityText("toilets") }
    private var wheelchairToilets: String? { amenityText("toilets:wheelchair") }

    private var hasAmenities: Bool {
        wifi != nil || outdoorSeating || wheelchair != nil || smoking != nil || toilets != nil || wheelchairToilets != nil
    }

    @ViewBuilder
    private var amenityRows: some View {
        if let wifi { WifiRow(wifi: wifi, actions: DetailActions(osmURL: DetailActions.osm(osmURL, at: center))) }
        if outdoorSeating { DetailRow(icon: "Trees", value: String(localized: "place.details.outdoorSeating")) }
        if let wheelchair {
            DetailRow(icon: "Accessibility", value: String(localized: wheelchair == "yes"
                ? "place.details.wheelchairAccessible" : "place.details.notWheelchairAccessible"))
        }
        if let smoking {
            DetailRow(icon: "Cigarette", value: String(localized: smoking == "no" ? "place.details.noSmoking"
                : smoking == "outside" ? "place.details.smokingOutside" : "place.details.smokingAllowed"))
        }
        if toilets != nil || wheelchairToilets != nil {
            DetailRow(icon: "Toilet", value: String(localized: wheelchairToilets == "yes" ? "place.details.wheelchairRestroom"
                : toilets == "yes" ? "place.details.hasRestroom" : "place.details.noRestroom"))
        }
    }
}

/// Sunday to Saturday, today in medium weight, then the time zone notice.
private struct WeekHours: View {
    let hours: OpeningHours
    let timezone: String?

    @Environment(\.locale) private var locale

    var body: some View {
        let today = PlaceHours.localDayAndTime(timezone: timezone).day
        VStack(alignment: .leading, spacing: 4) {
            ForEach(0..<7, id: \.self) { day in
                // Only the first span per day, as on the web (see Open questions).
                let slot = hours.regularHours.first { $0.day == day }
                HStack {
                    Text(PlaceHours.dayName(day, locale: locale))
                    Spacer()
                    Text(slot.map { "\(TimeFormat.clock($0.open, locale: locale)) – \(TimeFormat.clock($0.close, locale: locale))" }
                        ?? String(localized: "place.hours.closed"))
                }
                .fontWeight(day == today ? .medium : .regular)
                .foregroundStyle(day == today ? .primary : .secondary)
            }
            if let notice = PlaceHours.timezoneDifference(timezone, locale: locale) {
                Text("place.hours.localTimeNotice \(notice.localTime) \(notice.label)")
                    .font(.caption)
                    .foregroundStyle(.secondary)
                    .padding(.top, 8)
            }
        }
    }
}

/// Internet access, then the network name and password with copy buttons.
private struct WifiRow: View {
    let wifi: PlaceDetails.Wifi
    let actions: DetailActions

    @Environment(\.copyText) private var copyText

    var body: some View {
        HStack(alignment: .top, spacing: 12) {
            LucideGlyph(name: "Wifi").foregroundStyle(.secondary).padding(.top, 2)
            VStack(alignment: .leading, spacing: 4) {
                Text("place.osmTags.labels.internet_access").font(.subheadline).foregroundStyle(.secondary)
                Text(String(localized: String.LocalizationValue(wifi.labelKey)))
                field("place.osmTags.labels.internet_access_ssid", wifi.ssid)
                field("place.osmTags.labels.internet_access_password", wifi.password)
            }
            .frame(maxWidth: .infinity, alignment: .leading)
        }
        .contentShape(.rect)
        .detailActions(actions)
    }

    @ViewBuilder
    private func field(_ label: String.LocalizationValue, _ value: String?) -> some View {
        if let value, !value.isEmpty {
            let name = String(localized: label)
            HStack(spacing: 8) {
                Text(name).font(.caption).foregroundStyle(.secondary).frame(width: 96, alignment: .leading).lineLimit(1)
                Text(value).font(.subheadline).frame(maxWidth: .infinity, alignment: .leading)
                Button {
                    copyText(value, String(localized: "place.osmTags.copiedMessage \(name)"))
                } label: {
                    Image(systemName: "doc.on.doc").font(.footnote)
                }
                .buttonStyle(.borderless)
                .foregroundStyle(.secondary)
                .accessibilityLabel("general.copy")
            }
            .frame(minHeight: 32)
        }
    }
}
