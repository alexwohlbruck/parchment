import ParchmentKit
import SwiftUI

/// Contact, food and amenity details, as `DetailsList.vue`, in one inset-grouped Details section as Maps lays it
/// out. The server's amenity chips are rows here too.
struct DetailsList: View {
    let place: Place
    @Binding var isAddressExpanded: Bool
    @Binding var isHoursExpanded: Bool

    @Environment(\.locale) private var locale
    @State private var what3words: String?

    var body: some View {
        if hasContact || hasFood || hasAmenities || !chips.isEmpty {
            PlaceSection(title: "place.details.title") {
                contactRows
                foodRows
                amenityRows
                ForEach(chips, id: \.id) { DisplayChipRow(chip: $0) }
            }
            .task(id: center) {
                what3words = nil
                guard let center else { return }
                let address = await WhatFreeWordsService.shared.address(at: center)
                if !Task.isCancelled { what3words = address }
            }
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
            DetailRow(label: String(localized: "place.details.phoneNumber"), value: phone, link: URL(string: "tel:\(phone.filter { !$0.isWhitespace })"),
                      actions: copyActions(phone, label: "place.details.phoneNumber"))
        }
        ForEach(websites, id: \.self) { url in
            DetailRow(label: String(localized: "place.details.website"), value: url, link: SafeHref.url(url), actions: copyActions(url, label: "place.details.website"))
        }
        if let email {
            DetailRow(label: String(localized: "place.details.emailAddress"), value: email, link: SafeHref.url("mailto:\(email)"),
                      actions: copyActions(email, label: "place.details.emailAddress"))
        }
    }

    private func copyActions(_ value: String, label: String.LocalizationValue, at point: Coordinates? = nil) -> DetailActions {
        DetailActions(copyValue: value, copyMessage: t("place.osmTags.copiedMessage", ["label": String(localized: label)]),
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
            DetailDisclosure(label: String(localized: "place.details.address"), subtitle: AddressLines.secondary(address),
                             actions: actions, isExpanded: $isAddressExpanded) {
                Text(AddressLines.display(address)).multilineTextAlignment(.leading)
            } content: {
                let coordinates = String(format: "%.6f, %.6f", center.lat, center.lng)
                DetailRow(label: String(localized: "place.details.coordinates"), value: coordinates,
                          actions: copyActions(coordinates, label: "place.details.coordinates", at: center))
                let plusCode = OpenLocationCode.encode(latitude: center.lat, longitude: center.lng)
                DetailRow(label: String(localized: "place.details.plusCode"), value: plusCode,
                          actions: copyActions(plusCode, label: "place.details.plusCode", at: center))
                if let what3words {
                    DetailRow(label: String(localized: "place.details.what3words"), value: what3words,
                              actions: copyActions(what3words, label: "place.details.what3words", at: center))
                }
            }
        } else {
            DetailRow(label: String(localized: "place.details.address"), value: AddressLines.display(address),
                      description: AddressLines.secondary(address), actions: actions)
        }
    }

    /// The week's hours behind a disclosure, with today's as the value; the header already says whether it's open.
    @ViewBuilder
    private func hoursRow(_ hours: OpeningHours) -> some View {
        let status = PlaceHours.resolve(hours, timezone: place.timezone)
        let showsWeek = !hours.regularHours.isEmpty && !hours.isPermanentlyClosed && !hours.isOpen24_7
        let title = showsWeek ? WeekHours.span(hours, day: PlaceHours.localDayAndTime(timezone: place.timezone).day, locale: locale)
            : status.map { PlaceHours.describe($0, locale: locale).line } ?? PlaceHours.formatRaw(hours)
        let color: Color? = showsWeek ? nil : status.map { Self.statusColor($0.state) }
        let actions = DetailActions(copyValue: copyHours(hours).nilIfEmpty, copyMessage: String(localized: "place.details.hoursCopied"),
                                    osmURL: osmURL)
        if showsWeek {
            DetailDisclosure(label: String(localized: "search.hours.label"), actions: actions, isExpanded: $isHoursExpanded) {
                Text(title).foregroundStyle(color ?? .primary)
            } content: {
                WeekHours(hours: hours, timezone: place.timezone)
            }
        } else if !title.isEmpty {
            DetailRow(label: String(localized: "search.hours.label"), actions: actions) {
                Text(title).foregroundStyle(color ?? .primary)
            }
        }
    }

    /// The system's green, orange and red, as Maps colours opening hours.
    static func statusColor(_ state: OpeningStatus.State) -> Color {
        switch state {
        case .open, .open24_7: .green
        case .opensLater, .temporarilyClosed: .orange
        case .closed, .permanentlyClosed: .red
        }
    }

    /// The summary the web copies (`formatOpeningHours`).
    private func copyHours(_ hours: OpeningHours) -> String {
        guard let raw = hours.rawText, !raw.isEmpty else { return "" }
        if hours.isPermanentlyClosed { return String(localized: "place.hours.permanentlyClosed") }
        if hours.isTemporarilyClosed {
            guard let date = hours.nextOpenDate.flatMap(Self.parseDate) else { return String(localized: "place.hours.temporarilyClosed") }
            return t("place.hours.temporarilyClosedUntil", ["date": date.formatted(date: .numeric, time: .omitted)])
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
        if !cuisines.isEmpty {
            DetailRow(label: String(localized: "place.osmTags.labels.cuisine")) {
                Text(cuisines.joined(separator: ", "))
            }
        }
        ForEach(dietChips, id: \.id) { DisplayChipRow(chip: $0) }
    }

    /// The server's chips that aren't about diet, which the web draws under the actions.
    private var chips: [DisplayChip] { place.displayChips.filter { $0.section == nil } }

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
        if outdoorSeating { DetailFactRow(icon: "Trees") { Text("place.details.outdoorSeating") } }
        if let wheelchair {
            DetailFactRow(icon: "Accessibility") {
                Text(wheelchair == "yes" ? "place.details.wheelchairAccessible" : "place.details.notWheelchairAccessible")
            }
        }
        if let smoking {
            DetailFactRow(icon: "Cigarette") {
                Text(smoking == "no" ? "place.details.noSmoking"
                    : smoking == "outside" ? "place.details.smokingOutside" : "place.details.smokingAllowed")
            }
        }
        if toilets != nil || wheelchairToilets != nil {
            DetailFactRow(icon: "Toilet") {
                Text(wheelchairToilets == "yes" ? "place.details.wheelchairRestroom"
                    : toilets == "yes" ? "place.details.hasRestroom" : "place.details.noRestroom")
            }
        }
    }
}

/// Sunday to Saturday, today in semibold, then the time zone notice.
private struct WeekHours: View {
    let hours: OpeningHours
    let timezone: String?

    /// Only the first span per day, as on the web (see Open questions).
    static func span(_ hours: OpeningHours, day: Int, locale: Locale) -> String {
        hours.regularHours.first { $0.day == day }
            .map { "\(TimeFormat.clock($0.open, locale: locale)) – \(TimeFormat.clock($0.close, locale: locale))" }
            ?? String(localized: "place.hours.closed")
    }

    @Environment(\.locale) private var locale

    var body: some View {
        let today = PlaceHours.localDayAndTime(timezone: timezone).day
        VStack(alignment: .leading, spacing: 6) {
            ForEach(0..<7, id: \.self) { day in
                HStack {
                    Text(PlaceHours.dayName(day, locale: locale))
                    Spacer()
                    Text(Self.span(hours, day: day, locale: locale))
                }
                .font(.subheadline)
                .fontWeight(day == today ? .semibold : .regular)
                .foregroundStyle(day == today ? .primary : .secondary)
            }
            if let notice = PlaceHours.timezoneDifference(timezone, locale: locale) {
                Text(verbatim: t("place.hours.localTimeNotice", ["time": notice.localTime, "zone": notice.label]))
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
            VStack(alignment: .leading, spacing: 2) {
                Text("place.osmTags.labels.internet_access").font(.footnote).foregroundStyle(.secondary)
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
                    copyText(value, t("place.osmTags.copiedMessage", ["label": name]))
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
