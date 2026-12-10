import ParchmentKit
import SwiftUI

/// `PlaceBooking.vue`: how to book the place for the chosen plan, hotel prices for a stay, and where to order delivery,
/// stacked above `content`, which also hosts the lookups while there's nothing to show.
struct PlaceBooking<Content: View>: View {
    let place: Place
    let spacing: CGFloat
    @ViewBuilder let content: Content

    @State private var plan = PlaceStay.defaultPlan()
    @State private var venues: BookingVenues?
    @State private var venuesLoading = false
    @State private var offers: StayOffers?
    @State private var offersLoading = false
    @Environment(\.locale) private var locale

    private var tags: [String: String] { place.tags ?? [:] }
    private var placeId: String? { ListingProviders.placeId(place.externalIds) }
    private var actions: [PlaceAction] { place.actions }

    private var kind: BookingKind? {
        let knownElsewhere = !(venues?.venues.isEmpty ?? true) || actions.contains { $0.kind == .reservation }
        return BookingKind.effective(tags, knownElsewhere: knownElsewhere)
    }

    private var target: PlaceBookingLinks.Target {
        let address = place.address?.value
        return .init(name: place.name?.value ?? "", tags: tags, center: place.geometry?.value.center, locality: address?.locality,
                     region: address?.region, countryCode: address?.countryCode, plan: PlaceStay.venuePlan(plan),
                     venues: venues?.venues ?? [:], unlisted: venues?.unlisted ?? [], actions: actions, kind: kind)
    }

    private var venuesQuery: String? {
        BookingKind.isDining(tags) || BookingKind.isLodging(tags) ? placeId : nil
    }

    private var stayQuery: BookingService.StayQuery? {
        guard kind == .stay, let placeId else { return nil }
        let market = PlaceStay.guestMarket(AppLanguage.current.rawValue)
        return .init(id: placeId, checkin: plan.day, checkout: PlaceStay.addNights(plan.day, plan.nights), adults: plan.party,
                     currency: market.currency, nationality: market.nationality)
    }

    var body: some View {
        let links = PlaceBookingLinks.links(target)
        let delivery = PlaceBookingLinks.deliveryLinks(actions)
        VStack(alignment: .leading, spacing: spacing) {
            if (kind != nil && !links.isEmpty) || !delivery.isEmpty {
                card(links: links, delivery: delivery)
            }
            content
        }
        .task(id: venuesQuery) { await loadVenues() }
        .task(id: stayQuery) { await loadOffers() }
    }

    // MARK: Card

    private var priced: Bool { !(offers?.offers.isEmpty ?? true) }
    private var comparing: Bool { priced || offersLoading }

    private func card(links: [PlaceBookingLinks.Link], delivery: [PlaceBookingLinks.DeliveryLink]) -> some View {
        let booking = kind != nil && !links.isEmpty
        return PlaceSection {
            VStack(alignment: .leading, spacing: 10) {
                header
                if kind != .ahead && !links.isEmpty { planChips }
                if booking && !comparing && !venuesLoading && links.contains(where: \.search) { caption("place.booking.notLinked") }
            }
            if comparing {
                StayPrices(offers: offers, loading: offersLoading, nights: plan.nights)
                if priced {
                    BookingRow(url: PlaceBookingLinks.googleHotelsSearchURL(target), title: t("place.booking.offers.moreOnGoogleHotels")) {
                        BookingLogo(brand: BookingBrand.named("googleHotels"))
                    }
                }
            } else if venuesLoading {
                ForEach(0..<2, id: \.self) { _ in BookingRowSkeleton() }
            } else {
                if booking { ForEach(links, id: \.self) { linkRow($0) } }
                ForEach(Array(delivery.enumerated()), id: \.element.name) { index, link in
                    VStack(alignment: .leading, spacing: 2) {
                        if index == 0 && booking { caption("place.booking.delivery").padding(.top, 4) }
                        BookingRow(url: link.url, title: link.name) {
                            BookingLogo(brand: link.brand.flatMap(BookingBrand.named), name: link.name)
                        }
                    }
                }
            }
        }
    }

    private var header: some View {
        HStack(spacing: 12) {
            Image(systemName: kind == nil ? "bag" : kind == .stay ? "bed.double" : "calendar.badge.checkmark")
                .font(.body)
                .foregroundStyle(.secondary)
                .frame(width: 20)
            VStack(alignment: .leading, spacing: 1) {
                Text(verbatim: title).font(.headline)
                if let subtitle { Text(verbatim: subtitle).font(.footnote).foregroundStyle(.secondary) }
            }
        }
        .accessibilityElement(children: .combine)
        .accessibilityAddTraits(.isHeader)
    }

    private var title: String {
        if comparing { return t("place.booking.offers.title") }
        return kind.map { t("place.booking.title.\($0.rawValue)") } ?? t("place.booking.delivery")
    }

    /// "Takes reservations" only repeats the title; a stronger policy is worth saying.
    private var subtitle: String? {
        if comparing { return t("place.booking.offers.subtitle") }
        guard let policy = BookingKind.policy(tags), policy != .yes, kind != .stay else { return nil }
        return t("place.booking.policy.\(policy.rawValue)")
    }

    private func caption(_ key: String) -> some View {
        Text(verbatim: t(key)).font(.footnote).foregroundStyle(.secondary).padding(.leading, 32)
    }

    // MARK: Plan

    private var planChips: some View {
        ScrollView(.horizontal) {
            HStack(spacing: 8) {
                chip(dayLabel(plan.day), selection: $plan.day, options: PlaceStay.upcomingDays().map { ($0, dayLabel($0)) })
                if kind == .stay {
                    chip(t("place.booking.nights", count: plan.nights), selection: $plan.nights,
                         options: PlaceStay.stayNights.map { ($0, t("place.booking.nights", count: $0)) })
                }
                chip(partyLabel(plan.party), selection: $plan.party, options: PlaceStay.partySizes.map { ($0, partyLabel($0)) })
            }
            .padding(.leading, 32)
        }
        .scrollIndicators(.hidden)
        .scrollClipDisabled()
    }

    private func chip<Value: Hashable>(_ label: String, selection: Binding<Value>, options: [(Value, String)]) -> some View {
        Menu {
            Picker(selection: selection) {
                ForEach(options, id: \.0) { Text(verbatim: $0.1).tag($0.0) }
            } label: { EmptyView() }
        } label: {
            HStack(spacing: 4) {
                Text(verbatim: label)
                Image(systemName: "chevron.up.chevron.down").font(.caption2.weight(.semibold)).foregroundStyle(.secondary)
            }
            .font(.subheadline.weight(.medium))
        }
        .menuStyle(.button)
        .buttonStyle(.bordered)
        .buttonBorderShape(.capsule)
        .controlSize(.small)
        .tint(.primary)
    }

    private func partyLabel(_ n: Int) -> String {
        t(kind == .stay ? "place.booking.guests" : "place.booking.party", count: n)
    }

    private func dateLabel(_ day: String) -> String {
        KeepUntil.date(day)?.formatted(.dateTime.weekday(.abbreviated).month(.abbreviated).day().locale(locale)) ?? day
    }

    private func dayLabel(_ day: String) -> String {
        guard let kind, let key = PlaceStay.dayLabel(day, kind: kind) else { return dateLabel(day) }
        return t("place.booking.day.\(key.rawValue)")
    }

    private func whenLabel(_ day: String) -> String {
        guard let kind, let key = PlaceStay.dayLabel(day, kind: kind) else { return t("place.booking.when.date", ["date": dateLabel(day)]) }
        return t("place.booking.when.\(key.rawValue)")
    }

    // MARK: Links

    private func linkRow(_ link: PlaceBookingLinks.Link) -> some View {
        BookingRow(url: link.url, title: linkLabel(link), logo: {
            BookingLogo(brand: linkBrand(link), systemImage: link.provider == .ownSite ? "globe" : link.provider == .search ? "magnifyingglass" : nil,
                        name: linkLabel(link))
        }, detail: {
            if let hint = linkHint(link) { Text(verbatim: hint) }
        })
    }

    private func linkLabel(_ link: PlaceBookingLinks.Link) -> String {
        if link.provider == .search { return t("place.booking.searchWeb") }
        let site = link.name ?? t("place.booking.providers.\(link.provider.key)")
        return link.search ? t("place.booking.searchOn", ["site": site]) : site
    }

    private func linkBrand(_ link: PlaceBookingLinks.Link) -> BookingBrand? {
        switch link.provider {
        case .venue, .googleHotels: BookingBrand.named(link.provider.key)
        case .other: BookingBrand.of(url: link.url)
        case .ownSite, .search: nil
        }
    }

    /// What the page shows: a booking site opens prefilled, anyone else's site just opens.
    private func linkHint(_ link: PlaceBookingLinks.Link) -> String? {
        if link.search { return nil }
        if link.provider == .ownSite || (link.provider == .other && linkBrand(link) == nil) { return WebLink.siteName(link.url) }
        switch kind {
        case .table: return t("place.booking.seeTimes", ["party": partyLabel(plan.party), "when": whenLabel(plan.day)])
        case .stay: return t("place.booking.seeRooms", ["guests": partyLabel(plan.party), "nights": t("place.booking.nights", count: plan.nights)])
        default: return nil
        }
    }

    // MARK: Loading

    private func loadVenues() async {
        venues = nil
        guard let venuesQuery else { venuesLoading = false; return }
        venuesLoading = true
        let result = try? await BookingService.shared.venues(id: venuesQuery)
        guard !Task.isCancelled else { return }
        venues = result
        venuesLoading = false
    }

    private func loadOffers() async {
        offers = nil
        guard let stayQuery else { offersLoading = false; return }
        offersLoading = true
        let result = try? await BookingService.shared.stayOffers(stayQuery)
        guard !Task.isCancelled else { return }
        offers = result ?? nil
        offersLoading = false
    }
}
