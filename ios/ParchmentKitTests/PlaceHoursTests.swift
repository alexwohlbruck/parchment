import Foundation
import Testing
@testable import ParchmentKit

/// The cases of `web/src/lib/place/place-hours.test.ts`, with the clock injected.
struct PlaceHoursTests {
    private let mon = 1, tue = 2, sat = 6
    private let utc = TimeZone(identifier: "UTC")!
    private let english = Locale(identifier: "en_US")

    private func hours(_ slots: [OpeningTime], _ build: (inout OpeningHours) -> Void = { _ in }) -> OpeningHours {
        var hours = OpeningHours(regularHours: slots)
        build(&hours)
        return hours
    }

    /// Formatters put a narrow no-break space before AM and PM.
    private func plain(_ text: String?) -> String? { text?.replacingOccurrences(of: "\u{202F}", with: " ") }

    private func at(_ iso: String) -> Date { try! Date(iso, strategy: .iso8601) }

    private func status(_ hours: OpeningHours?, _ iso: String, zone: String = "UTC") -> OpeningStatus? {
        PlaceHours.resolve(hours, timezone: zone, now: at(iso), deviceZone: utc)
    }

    @Test func overnightSpans() {
        let bar = hours([OpeningTime(day: sat, open: "22:00", close: "02:00")])
        #expect(status(bar, "2026-08-22T23:30:00Z")?.isOpen == true)
        #expect(status(bar, "2026-08-23T01:00:00Z")?.isOpen == true)
        #expect(status(bar, "2026-08-23T02:30:00Z")?.isOpen == false)
        #expect(status(bar, "2026-08-22T21:00:00Z")?.isOpen == false)
        #expect(status(bar, "2026-08-22T23:30:00Z")?.closesAt == "02:00")
    }

    @Test func ordinarySpans() {
        let shop = hours([OpeningTime(day: mon, open: "09:00", close: "17:00"), OpeningTime(day: tue, open: "09:00", close: "17:00")])
        #expect(status(shop, "2026-08-17T12:00:00Z")?.isOpen == true)
        let before = status(shop, "2026-08-17T08:00:00Z")
        #expect(before?.isOpen == false)
        #expect(before?.opensAt == "09:00")
        #expect(before?.opensDay == nil)
        let after = status(shop, "2026-08-17T18:00:00Z")
        #expect(after?.opensAt == "09:00")
        #expect(after?.opensDay == tue)
        #expect(status(hours([OpeningTime(day: mon, open: "09:00", close: "17:00")]), "2026-08-23T20:00:00Z")?.opensDay == mon)
        #expect(status(shop, "2026-08-17T17:00:00Z")?.isOpen == false)
    }

    @Test func thePlaceClockDecides() {
        let tokyoShop = hours([OpeningTime(day: mon, open: "09:00", close: "17:00")])
        #expect(status(tokyoShop, "2026-08-17T03:00:00Z", zone: "Asia/Tokyo")?.isOpen == true)
        #expect(status(tokyoShop, "2026-08-17T03:00:00Z", zone: "America/New_York")?.isOpen == false)
    }

    @Test func nonScheduleStates() {
        let now = "2026-08-17T12:00:00Z"
        #expect(status(hours([]) { $0.isOpen24_7 = true }, now) == OpeningStatus(isOpen: true, state: .open24_7))
        #expect(status(hours([]) { $0.isPermanentlyClosed = true }, now) == OpeningStatus(isOpen: false, state: .permanentlyClosed))
        #expect(status(hours([]) { $0.isTemporarilyClosed = true }, now) == OpeningStatus(isOpen: false, state: .temporarilyClosed))
        #expect(status(hours([]), now) == nil)
        #expect(status(nil, now) == nil)
    }

    @Test func hoursThatMeetAtMidnight() {
        let late = hours([OpeningTime(day: mon, open: "18:00", close: "00:00"), OpeningTime(day: tue, open: "00:00", close: "02:00")])
        #expect(status(late, "2026-08-17T20:00:00Z")?.closesAt == "02:00")
        let always = hours((0..<7).map { OpeningTime(day: $0, open: "00:00", close: "00:00") })
        #expect(status(always, "2026-08-17T20:00:00Z")?.state == .open24_7)
    }

    @Test func timezoneNotice() {
        let now = at("2026-08-17T03:00:00Z")
        let newYork = TimeZone(identifier: "America/New_York")!
        #expect(PlaceHours.timezoneDifference("America/New_York", now: now, deviceZone: newYork) == nil)
        #expect(PlaceHours.timezoneDifference("Europe/Lisbon", now: now, deviceZone: newYork, locale: english)
            == PlaceHours.timezoneDifference("Europe/London", now: now, deviceZone: newYork, locale: english))
        let notice = PlaceHours.timezoneDifference("Asia/Tokyo", now: now, deviceZone: newYork, locale: english)
        #expect(plain(notice?.localTime) == "12:00 PM")
        #expect(notice?.label == "GMT+9")
        #expect(PlaceHours.timezoneDifference(nil) == nil)
        #expect(PlaceHours.timezoneDifference("Not/AZone") == nil)
    }

    @Test func rawExpression() {
        #expect(PlaceHours.formatRaw(hours([]) { $0.rawText = "Apr-Oct Mo-Su 09:00-18:00; Nov-Mar 10:00-16:00" })
            == "Apr-Oct Mo-Su 09:00-18:00 · Nov-Mar 10:00-16:00")
        #expect(PlaceHours.formatRaw(hours([]) { $0.rawText = "\"Temporarily closed\"" }) == "Temporarily closed")
        #expect(PlaceHours.formatRaw(hours([])) == "")
        #expect(PlaceHours.formatRaw(nil) == "")
    }

    @Test func describesTheStatus() {
        let open = PlaceHours.describe(OpeningStatus(isOpen: true, state: .open, closesAt: "17:00"), locale: english)
        #expect(open.text == "Open now")
        #expect(plain(open.detail) == "Closes 5 PM")
        #expect(plain(open.line) == "Open now · Closes 5 PM")
        #expect(plain(PlaceHours.describe(OpeningStatus(isOpen: false, state: .opensLater, opensAt: "09:30"), locale: english).text)
            == "Opens at 9:30 AM")
        #expect(plain(PlaceHours.describe(OpeningStatus(isOpen: false, state: .opensLater, opensAt: "09:00", opensDay: 1), locale: english).text)
            == "Opens Monday at 9 AM")
        #expect(PlaceHours.describe(OpeningStatus(isOpen: true, state: .open24_7), locale: english).text == "Open 24/7")
        #expect(PlaceHours.describe(OpeningStatus(isOpen: false, state: .permanentlyClosed), locale: english).text == "Permanently closed")
        #expect(OpeningStatusText(text: "Closed").line == "Closed")
    }

    /// Acceptance check 8: a place open 9–17, at noon and at 07:00 on its clock.
    @Test func openNineToFive() {
        let shop = hours((0..<7).map { OpeningTime(day: $0, open: "09:00", close: "17:00") })
        let noon = status(shop, "2026-08-17T12:00:00Z")!
        #expect(plain(PlaceHours.describe(noon, locale: english).line) == "Open now · Closes 5 PM")
        let early = status(shop, "2026-08-17T07:00:00Z")!
        #expect(plain(PlaceHours.describe(early, locale: english).line) == "Opens at 9 AM")
    }

    @Test func clockFollowsTheLocale() {
        #expect(plain(TimeFormat.clock("17:00", omitZeroMinutes: true, locale: english)) == "5 PM")
        #expect(plain(TimeFormat.clock("17:30", omitZeroMinutes: true, locale: english)) == "5:30 PM")
        #expect(plain(TimeFormat.clock("09:00", locale: english)) == "9:00 AM")
        #expect(TimeFormat.clock("17:00", omitZeroMinutes: true, locale: Locale(identifier: "es_ES")) == "17:00")
    }
}
