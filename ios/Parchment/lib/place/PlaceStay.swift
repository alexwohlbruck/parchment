import Foundation

/// `lib/place/place-stay.ts`: the booking plan, its days and times, and hotel prices sorted for showing.
nonisolated enum PlaceStay {
    /// Who is going and when. A stay lasts `nights`; a table ignores it.
    struct Plan: Equatable, Sendable {
        var party: Int
        /// Local day, YYYY-MM-DD.
        var day: String
        var nights: Int
    }

    enum DayLabel: String, Sendable {
        case tonight, today, tomorrow
    }

    struct OfferGroups: Equatable, Sendable {
        var featured: [StayOffer]
        var others: [StayOffer]
        /// Sellers left out of `others` until expanded.
        var hidden: Int
        /// The cheapest nightly price among the hidden sellers.
        var hiddenFrom: StayMoney?
    }

    static let partySizes = Array(1...8)
    static let stayNights = [1, 2, 3, 4, 5, 6, 7, 10, 14]
    private static let daysAhead = 14
    private static let shownOthers = 3

    private static let euroRegions: Set = Set("AT BE HR CY EE FI FR DE GR IE IT LV LT LU MT NL PT SK SI ES".split(separator: " ").map(String.init))
    private static let regionCurrencies = [
        "US": "USD", "GB": "GBP", "CA": "CAD", "AU": "AUD", "NZ": "NZD", "MX": "MXN", "JP": "JPY",
        "CH": "CHF", "SE": "SEK", "NO": "NOK", "DK": "DKK", "BR": "BRL", "AR": "ARS", "CO": "COP", "CL": "CLP",
    ]

    static func addNights(_ day: String, _ nights: Int, calendar: Calendar = .current) -> String {
        guard let date = KeepUntil.date(day, calendar: calendar) else { return day }
        return KeepUntil.localDay(KeepUntil.addDays(date, nights, calendar: calendar), calendar: calendar)
    }

    /// Two people, tonight, one night: the booking most people make.
    static func defaultPlan(now: Date = .now, calendar: Calendar = .current) -> Plan {
        Plan(party: 2, day: KeepUntil.localDay(now, calendar: calendar), nights: 1)
    }

    static func upcomingDays(now: Date = .now, calendar: Calendar = .current) -> [String] {
        let today = KeepUntil.localDay(now, calendar: calendar)
        return (0..<daysAhead).map { addNights(today, $0, calendar: calendar) }
    }

    /// The guest's currency and country, from the app locale's region.
    static func guestMarket(_ locale: String) -> (currency: String, nationality: String) {
        let parts = locale.split(whereSeparator: { $0 == "-" || $0 == "_" })
        let region = parts.count > 1 ? parts[1].uppercased() : "US"
        let currency = euroRegions.contains(region) ? "EUR" : regionCurrencies[region] ?? "USD"
        let isCountry = region.count == 2 && region.allSatisfy { $0.isASCII && $0.isUppercase }
        return (currency, isCountry ? region : "US")
    }

    /// Dinner time on the chosen day, or the next half hour when that has passed.
    static func tableTime(_ day: String, now: Date = .now, calendar: Calendar = .current) -> String {
        guard let noon = KeepUntil.date(day, calendar: calendar),
              var at = calendar.date(bySettingHour: 19, minute: 0, second: 0, of: noon) else { return "\(day)T19:00" }
        if at < now {
            let hour = calendar.dateInterval(of: .hour, for: now)?.start ?? now
            at = hour.addingTimeInterval(calendar.component(.minute, from: now) < 30 ? 30 * 60 : 60 * 60)
        }
        let parts = calendar.dateComponents([.hour, .minute], from: at)
        return String(format: "%@T%02d:%02d", KeepUntil.localDay(at, calendar: calendar), parts.hour ?? 0, parts.minute ?? 0)
    }

    static func dayLabel(_ day: String, kind: BookingKind, now: Date = .now, calendar: Calendar = .current) -> DayLabel? {
        let today = KeepUntil.localDay(now, calendar: calendar)
        if day == today { return kind == .stay || kind == .table ? .tonight : .today }
        if day == addNights(today, 1, calendar: calendar) { return .tomorrow }
        return nil
    }

    /// The plan as booking sites read it.
    static func venuePlan(_ plan: Plan, now: Date = .now) -> VenuePlan {
        VenuePlan(party: plan.party, day: plan.day, checkout: addNights(plan.day, plan.nights), tableTime: tableTime(plan.day, now: now))
    }

    /// A night's price with taxes and fees, so sellers compare like for like; the pre-tax rate only when that's all there is.
    static func nightlyPrice(_ offer: StayOffer, nights: Int) -> StayMoney? {
        guard let total = offer.total else { return offer.nightly }
        return StayMoney(amount: (total.amount / Double(max(1, nights))).rounded(.toNearestOrAwayFromZero), currency: total.currency)
    }

    /// Featured sellers above everyone else cheapest first, optionally only those that cancel free, with the long tail folded away.
    static func groupOffers(_ offers: [StayOffer], nights: Int, freeCancellationOnly: Bool, expanded: Bool) -> OfferGroups {
        let price = { (offer: StayOffer) in nightlyPrice(offer, nights: nights)?.amount ?? .infinity }
        let kept = freeCancellationOnly ? offers.filter(\.freeCancellation) : offers
        let featured = kept.filter(\.featured)
        let rest = kept.filter { !$0.featured }.enumerated().sorted { a, b in
            price(a.element) == price(b.element) ? a.offset < b.offset : price(a.element) < price(b.element)
        }.map(\.element)
        let others = expanded ? rest : Array(rest.prefix(shownOthers))
        let folded = rest.dropFirst(others.count)
        return OfferGroups(featured: featured, others: others, hidden: folded.count,
                           hiddenFrom: folded.first.flatMap { nightlyPrice($0, nights: nights) })
    }
}
