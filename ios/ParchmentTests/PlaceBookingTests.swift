import Foundation
@testable import Parchment
@testable import ParchmentKit
import Testing

/// The web's `place-booking`, `place-stay`, `listing-providers` and server `booking-venues` tests, run against the ports.
struct PlaceBookingLinksTests {
    private let restaurant = PlaceBookingLinks.Target(
        name: "Supperland", tags: ["amenity": "restaurant", "reservation": "recommended"],
        center: Coordinates(lat: 35.2201234, lng: -80.8123456), locality: "Charlotte", region: "NC", countryCode: "US")
    private let hotel = PlaceBookingLinks.Target(
        name: "The Ivey’s Hotel", tags: ["tourism": "hotel"], center: Coordinates(lat: 35.2271, lng: -80.8431),
        locality: "Charlotte", region: "NC", countryCode: "US")
    private let plan = VenuePlan(party: 2, day: "2026-11-25", checkout: "2026-11-26", tableTime: "2026-11-25T19:00")

    private func providers(_ target: PlaceBookingLinks.Target) -> [String] {
        PlaceBookingLinks.links(target).map(\.provider.key)
    }

    private func with(_ target: PlaceBookingLinks.Target, _ change: (inout PlaceBookingLinks.Target) -> Void) -> PlaceBookingLinks.Target {
        var copy = target
        change(&copy)
        return copy
    }

    private func query(_ url: String) -> [String: String] {
        Dictionary(URLComponents(string: url)?.queryItems?.map { ($0.name, ($0.value ?? "").replacingOccurrences(of: "+", with: " ")) } ?? [],
                   uniquingKeysWith: { a, _ in a })
    }

    @Test func reservationPolicy() {
        for value in ["yes", "recommended", "required"] { #expect(BookingKind.policy(["reservation": value])?.rawValue == value) }
        #expect(BookingKind.policy(["reservation": "no"]) == nil)
        #expect(BookingKind.policy(["reservation": "members_only"]) == nil)
        #expect(BookingKind.policy(nil) == nil)
        #expect(BookingKind.policy(["reservations": "Required"]) == .required)
    }

    @Test func usRestaurantSearches() {
        #expect(providers(restaurant) == ["opentable", "resy", "search"])
        #expect(PlaceBookingLinks.links(restaurant).allSatisfy { $0.search })
    }

    @Test func nothingToBook() {
        #expect(PlaceBookingLinks.links(with(restaurant) { $0.tags = ["amenity": "restaurant"] }).isEmpty)
        #expect(PlaceBookingLinks.links(with(restaurant) { $0.tags = ["amenity": "restaurant", "reservation": "no"] }).isEmpty)
        #expect(PlaceBookingLinks.links(with(restaurant) { $0.name = "  " }).isEmpty)
    }

    @Test func ownPageFirst() {
        let links = PlaceBookingLinks.links(with(restaurant) { $0.tags["website:booking"] = "https://supperland.example/book" })
        #expect(links == [.init(provider: .ownSite, url: "https://supperland.example/book")])
    }

    @Test func taggedProviderPageReplacesSearches() {
        let url = "https://resy.com/cities/charlotte-nc/venues/supperland"
        #expect(PlaceBookingLinks.links(with(restaurant) { $0.tags["reservation:website"] = url }) == [.init(provider: .venue(.resy), url: url)])
    }

    @Test func skipsNonWebBookingURLs() {
        #expect(providers(with(restaurant) { $0.tags["website:booking"] = "javascript:alert(1)" }) == ["opentable", "resy", "search"])
    }

    @Test func diningAndOtherPlaces() {
        #expect(providers(with(restaurant) { $0.name = "Lake Norman Campground"; $0.tags = ["tourism": "camp_site", "reservation": "required"] }) == ["search"])
        #expect(providers(with(restaurant) { $0.tags = ["shop": "deli", "cuisine": "italian", "reservation": "yes"] }).contains("opentable"))
        #expect(providers(with(restaurant) { $0.locality = "Paris"; $0.region = "IDF"; $0.countryCode = "FR" }) == ["opentable", "search"])
    }

    @Test func storedVenuesArePrefilled() {
        let links = PlaceBookingLinks.links(with(restaurant) { $0.plan = plan; $0.venues = [.resy: "charlotte-nc/supperland"] })
        #expect(links == [.init(provider: .venue(.resy), url: "https://resy.com/cities/charlotte-nc/venues/supperland?date=2026-11-25&seats=2")])
        let stay = PlaceBookingLinks.links(with(hotel) { $0.plan = plan; $0.venues = [.bookingcom: "us/the-iveys"] })
        #expect(stay.first?.url == "https://www.booking.com/hotel/us/the-iveys.html?checkin=2026-11-25&checkout=2026-11-26&group_adults=2&no_rooms=1")
    }

    @Test func reservationActionsLabelledBySite() {
        let links = PlaceBookingLinks.links(with(restaurant) {
            $0.actions = [
                .init(kind: .reservation, url: "https://www.opentable.com/r/the-tavern-at-gramercy-tavern-new-york"),
                .init(kind: .reservation, url: "https://www.exploretock.com/atomix"),
                .init(kind: .reservation, url: "https://supperland.example/reserve"),
                .init(kind: .delivery, url: "https://www.ubereats.com/store/x"),
            ]
        })
        #expect(links.map(\.provider.key) == ["opentable", "tock", "other"])
        #expect(links[2] == .init(provider: .other, url: "https://supperland.example/reserve", name: "supperland.example"))
    }

    @Test func unlistedSitesAreNotSearched() {
        #expect(providers(with(restaurant) { $0.unlisted = [.resy] }) == ["opentable", "search"])
    }

    @Test func effectiveKind() {
        #expect(BookingKind.effective(["amenity": "restaurant"], knownElsewhere: true) == .table)
        #expect(BookingKind.effective(["amenity": "restaurant"], knownElsewhere: false) == nil)
        #expect(BookingKind.effective(["amenity": "restaurant", "reservation": "no"], knownElsewhere: true) == nil)
        #expect(BookingKind.effective(["shop": "books"], knownElsewhere: true) == nil)
    }

    @Test func bookingKind() {
        #expect(BookingKind.of(["amenity": "restaurant", "reservation": "yes"]) == .table)
        #expect(BookingKind.of(["tourism": "hotel"]) == .stay)
        #expect(BookingKind.of(["tourism": "hostel", "reservation": "recommended"]) == .stay)
        #expect(BookingKind.of(["tourism": "motel", "reservation": "no"]) == nil)
        #expect(BookingKind.of(["tourism": "camp_site", "reservation": "required"]) == .ahead)
        #expect(BookingKind.of(["amenity": "restaurant"]) == nil)
        #expect(BookingKind.of(nil) == nil)
    }

    @Test func deliveryLinks() {
        #expect(PlaceBookingLinks.deliveryLinks([
            .init(kind: .delivery, url: "https://www.ubereats.com/store/carbone/abc"),
            .init(kind: .delivery, url: "https://www.ubereats.com/store/carbone/def"),
            .init(kind: .delivery, url: "https://order.example.com/carbone"),
            .init(kind: .reservation, url: "https://resy.com/cities/ny/carbone"),
        ]) == [
            .init(name: "Uber Eats", url: "https://www.ubereats.com/store/carbone/abc", brand: "ubereats"),
            .init(name: "order.example.com", url: "https://order.example.com/carbone"),
        ])
    }

    @Test func lodging() {
        #expect(providers(hotel) == ["bookingcom", "expedia", "googleHotels"])
        #expect(providers(with(hotel) { $0.tags["website:booking"] = "https://ivey.example/stay" }) == ["venue"])
        let url = "https://www.booking.com/hotel/us/the-iveys.html"
        #expect(PlaceBookingLinks.links(with(hotel) { $0.tags["reservation:website"] = url }) == [.init(provider: .venue(.bookingcom), url: url)])
    }

    @Test func searchURLs() {
        let booking = PlaceBookingLinks.bookingComSearchURL(hotel)
        #expect(booking.hasPrefix("https://www.booking.com/searchresults.html?"))
        #expect(query(booking)["ss"] == "The Ivey’s Hotel, Charlotte")
        #expect(query(PlaceBookingLinks.bookingComSearchURL(with(hotel) { $0.locality = nil }))["ss"] == "The Ivey’s Hotel")

        let open = query(PlaceBookingLinks.openTableSearchURL(restaurant))
        #expect(open["term"] == "Supperland" && open["latitude"] == "35.22012" && open["longitude"] == "-80.81235")
        #expect(query(PlaceBookingLinks.openTableSearchURL(with(restaurant) { $0.center = nil }))["latitude"] == nil)

        #expect(query(PlaceBookingLinks.webSearchURL(restaurant))["q"] == "Supperland Charlotte reservations")
    }

    @Test func resySearchURL() {
        #expect(PlaceBookingLinks.resySearchURL(with(restaurant) { $0.name = "Dish & Co" }) == "https://resy.com/cities/charlotte-nc/search?query=Dish+%26+Co")
        #expect(PlaceBookingLinks.resySearchURL(with(restaurant) { $0.locality = "San José"; $0.region = "ca" })?
            .hasPrefix("https://resy.com/cities/san-jose-ca/search") == true)
        #expect(PlaceBookingLinks.resySearchURL(with(restaurant) { $0.region = "North Carolina" }) == nil)
        #expect(PlaceBookingLinks.resySearchURL(with(restaurant) { $0.region = "ON"; $0.countryCode = "CA" }) == nil)
        #expect(PlaceBookingLinks.resySearchURL(with(restaurant) { $0.locality = nil }) == nil)
        #expect(PlaceBookingLinks.resySearchURL(with(restaurant) {
            $0.locality = nil; $0.region = nil; $0.tags = ["addr:city": "Charlotte", "addr:state": "NC"]
        })?.contains("cities/charlotte-nc/") == true)
        #expect(PlaceBookingLinks.resySearchURL(with(restaurant) { $0.countryCode = nil }) != nil)
        #expect(PlaceBookingLinks.resySearchURL(with(restaurant) {
            $0.countryCode = nil; $0.locality = "Perth"; $0.region = "WA"; $0.center = Coordinates(lat: -31.95, lng: 115.86)
        }) == nil)
    }

    @Test func prefilledPlan() {
        let plan = VenuePlan(party: 4, day: "2026-11-27", checkout: "2026-11-29", tableTime: "2026-11-27T19:00")
        let open = query(PlaceBookingLinks.openTableSearchURL(with(restaurant) { $0.plan = plan }))
        #expect(open["covers"] == "4" && open["dateTime"] == "2026-11-27T19:00")
        let resy = query(PlaceBookingLinks.resySearchURL(with(restaurant) { $0.plan = plan })!)
        #expect(resy["seats"] == "4" && resy["date"] == "2026-11-27")
        let booking = query(PlaceBookingLinks.bookingComSearchURL(with(hotel) { $0.plan = plan }))
        #expect(booking["checkin"] == "2026-11-27" && booking["checkout"] == "2026-11-29" && booking["group_adults"] == "4")
        #expect(query(PlaceBookingLinks.openTableSearchURL(restaurant))["covers"] == nil)
    }
}

struct VenuePagesTests {
    @Test func readsVenuePages() {
        #expect(VenuePages.parse(.opentable, "https://www.opentable.com/r/carbone-new-york") == "r/carbone-new-york")
        #expect(VenuePages.parse(.opentable, "https://www.opentable.com/restref/client/?rid=1234") == "rid/1234")
        #expect(VenuePages.parse(.resy, "resy.com/cities/ny/venues/carbone/") == "ny/carbone")
        #expect(VenuePages.parse(.resy, "https://resy.com/cities/ny/search") == nil)
        #expect(VenuePages.parse(.bookingcom, "https://www.booking.com/hotel/us/the-iveys.en-gb.html") == "us/the-iveys")
        #expect(VenuePages.parse(.expedia, "https://www.expedia.com/Charlotte-Hotels-The-Iveys.h123.Hotel-Information") == "123")
        #expect(VenuePages.parse(.hotelscom, "https://www.hotels.com/ho456/") == "456")
        #expect(VenuePages.parse(.resy, "https://www.opentable.com/r/carbone") == nil)
        #expect(VenuePages.provider(of: "https://evil.example/resy.com") == nil)
    }

    @Test func buildsVenuePages() {
        let plan = VenuePlan(party: 3, day: "2026-11-25", checkout: "2026-11-27", tableTime: "2026-11-25T19:30")
        #expect(VenuePages.pageURL(.opentable, "rid/1234", plan: plan) == "https://www.opentable.com/restref/client/?rid=1234&covers=3&dateTime=2026-11-25T19%3A30")
        #expect(VenuePages.pageURL(.tock, "atomix", plan: plan) == "https://www.exploretock.com/atomix/search?date=2026-11-25&size=3&time=19%3A30")
        #expect(VenuePages.pageURL(.expedia, "123", plan: plan) == "https://www.expedia.com/h123.Hotel-Information?chkin=2026-11-25&chkout=2026-11-27&rm1=a3")
        #expect(VenuePages.pageURL(.hotelscom, "456") == "https://www.hotels.com/ho456/")
        #expect(VenuePages.pageURL(.tock, "../evil") == nil)
    }
}

struct PlaceStayTests {
    private let calendar = Calendar(identifier: .gregorian)
    private var afternoon: Date { calendar.date(from: DateComponents(year: 2026, month: 11, day: 25, hour: 15))! }
    private func at(_ day: Int, _ hour: Int, _ minute: Int) -> Date {
        calendar.date(from: DateComponents(year: 2026, month: 11, day: day, hour: hour, minute: minute))!
    }

    @Test func plan() {
        #expect(PlaceStay.defaultPlan(now: afternoon, calendar: calendar) == .init(party: 2, day: "2026-11-25", nights: 1))
        #expect(PlaceStay.addNights("2026-11-30", 1, calendar: calendar) == "2026-12-01")
        #expect(PlaceStay.addNights("2026-12-31", 2, calendar: calendar) == "2027-01-02")
        let days = PlaceStay.upcomingDays(now: afternoon, calendar: calendar)
        #expect(days.count == 14 && days.first == "2026-11-25" && days.last == "2026-12-08")
    }

    @Test func tableTime() {
        #expect(PlaceStay.tableTime("2026-11-26", now: afternoon, calendar: calendar) == "2026-11-26T19:00")
        #expect(PlaceStay.tableTime("2026-11-25", now: at(25, 20, 10), calendar: calendar) == "2026-11-25T20:30")
        #expect(PlaceStay.tableTime("2026-11-25", now: at(25, 23, 40), calendar: calendar) == "2026-11-26T00:00")
    }

    @Test func dayLabel() {
        #expect(PlaceStay.dayLabel("2026-11-25", kind: .stay, now: afternoon, calendar: calendar) == .tonight)
        #expect(PlaceStay.dayLabel("2026-11-25", kind: .ahead, now: afternoon, calendar: calendar) == .today)
        #expect(PlaceStay.dayLabel("2026-11-26", kind: .table, now: afternoon, calendar: calendar) == .tomorrow)
        #expect(PlaceStay.dayLabel("2026-11-28", kind: .table, now: afternoon, calendar: calendar) == nil)
    }

    @Test func guestMarket() {
        #expect(PlaceStay.guestMarket("en-US") == ("USD", "US"))
        #expect(PlaceStay.guestMarket("es-ES") == ("EUR", "ES"))
        #expect(PlaceStay.guestMarket("en-GB") == ("GBP", "GB"))
        #expect(PlaceStay.guestMarket("en") == ("USD", "US"))
    }

    private func offer(_ seller: String, _ featured: Bool, _ nightly: Double, free: Bool = false) -> StayOffer {
        StayOffer(seller: seller, featured: featured, nightly: StayMoney(amount: nightly, currency: "USD"), freeCancellation: free, url: "https://example.com")
    }

    @Test func groupOffers() {
        let offers = [offer("Official", true, 249), offer("Expedia", true, 249, free: true), offer("Super", false, 188),
                      offer("Booking", false, 200, free: true), offer("Agoda", false, 210), offer("Trip", false, 189),
                      offer("Hotels", false, 230, free: true)]
        let groups = PlaceStay.groupOffers(offers, nights: 1, freeCancellationOnly: false, expanded: false)
        #expect(groups.featured.map(\.seller) == ["Official", "Expedia"])
        #expect(groups.others.map(\.seller) == ["Super", "Trip", "Booking"])
        #expect(groups.hidden == 2 && groups.hiddenFrom == StayMoney(amount: 210, currency: "USD"))
        let expanded = PlaceStay.groupOffers(offers, nights: 1, freeCancellationOnly: false, expanded: true)
        #expect(expanded.hidden == 0 && expanded.hiddenFrom == nil)
        let free = PlaceStay.groupOffers(offers, nights: 1, freeCancellationOnly: true, expanded: false)
        #expect(free.featured.map(\.seller) == ["Expedia"] && free.others.map(\.seller) == ["Booking", "Hotels"])
    }

    @Test func nightlyPrice() {
        var withTotal = offer("Expedia", false, 249)
        withTotal.total = StayMoney(amount: 578, currency: "USD")
        #expect(PlaceStay.nightlyPrice(withTotal, nights: 2) == StayMoney(amount: 289, currency: "USD"))
        #expect(PlaceStay.nightlyPrice(offer("Expedia", false, 249), nights: 2) == StayMoney(amount: 249, currency: "USD"))
    }
}

struct ListingProvidersTests {
    @Test func names() {
        #expect(ListingProviders.name("opentable") == "OpenTable")
        #expect(ListingProviders.name("hotelbeds") == "Hotelbeds")
    }

    @Test func placeId() {
        #expect(ListingProviders.placeId(["osm": "way/12", "google": "ChIJ"]) == "way/12")
        #expect(ListingProviders.placeId(["google": "ChIJ"]) == nil)
        #expect(ListingProviders.placeId(["osm": "intersection/1"]) == nil)
    }

    @Test func title() {
        #expect(ListingProviders.title(id: "new-york-ny/carbone", name: "Carbone") == "Carbone")
        #expect(ListingProviders.title(id: "new-york-ny/carbone", name: nil) == "Carbone")
        #expect(ListingProviders.title(id: "r/gramercy-tavern-new-york", name: nil) == "Gramercy Tavern New York")
        #expect(ListingProviders.title(id: "4b5a1e2bf964a520", name: nil) == nil)
        #expect(ListingProviders.title(id: "rid/1234", name: nil) == nil)
        #expect(ListingProviders.title(id: "98765", name: nil) == nil)
    }
}
