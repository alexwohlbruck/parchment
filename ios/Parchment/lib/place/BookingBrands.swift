import Foundation

/// `lib/place/booking-brands.ts`: a booking or delivery site's mark, a coloured tile holding a letter or a 20×20 path.
nonisolated struct BookingBrand: Sendable, Equatable {
    let key: String
    let name: String
    /// Absent for a brand whose host also serves unrelated pages.
    let host: String?
    let background: String
    let foreground: String
    var letter: String?
    /// Drawn in `foreground` on a 20×20 grid, in place of the letter.
    var path: String?
    /// Second colour for a dot in the mark.
    var accent: String?

    static let all: [BookingBrand] = [
        .init(key: "opentable", name: "OpenTable", host: "(^|\\.)opentable\\.[a-z.]+$", background: "#DA3743", foreground: "#FFFFFF",
              path: "M8 5.6a4.4 4.4 0 1 1 0 8.8 4.4 4.4 0 0 1 0-8.8Zm0 2.2a2.2 2.2 0 1 0 0 4.4 2.2 2.2 0 0 0 0-4.4ZM14.6 8.6a1.4 1.4 0 1 1 0 2.8 1.4 1.4 0 0 1 0-2.8Z"),
        .init(key: "resy", name: "Resy", host: "(^|\\.)resy\\.com$", background: "#FF462D", foreground: "#FFFFFF", letter: "R"),
        .init(key: "tock", name: "Tock", host: "(^|\\.)exploretock\\.com$", background: "#1C1C1C", foreground: "#FFFFFF", letter: "T"),
        .init(key: "sevenrooms", name: "SevenRooms", host: "(^|\\.)sevenrooms\\.com$", background: "#0B1F3A", foreground: "#FFFFFF", letter: "7"),
        .init(key: "yelp", name: "Yelp", host: "(^|\\.)yelp\\.[a-z.]+$", background: "#D32323", foreground: "#FFFFFF", letter: "y"),
        .init(key: "bookingcom", name: "Booking.com", host: "(^|\\.)booking\\.com$", background: "#003580", foreground: "#FFFFFF", letter: "B",
              accent: "#00A2FF"),
        .init(key: "expedia", name: "Expedia", host: "(^|\\.)expedia\\.[a-z.]+$", background: "#FDDB32", foreground: "#191E3B",
              path: "M6 5.5h8.5V14h-2.4V9.6l-5.4 5.4L5 13.3l5.4-5.4H6Z"),
        .init(key: "hotelscom", name: "Hotels.com", host: "(^|\\.)hotels\\.com$", background: "#D32F2F", foreground: "#FFFFFF", letter: "H"),
        .init(key: "googleHotels", name: "Google Hotels", host: nil, background: "#FFFFFF", foreground: "#4285F4", letter: "G"),
        .init(key: "ubereats", name: "Uber Eats", host: "(^|\\.)ubereats\\.com$", background: "#06C167", foreground: "#142328", letter: "E"),
        .init(key: "doordash", name: "DoorDash", host: "(^|\\.)doordash\\.com$", background: "#FF3008", foreground: "#FFFFFF",
              path: "M3.5 6.5h8.2a4.2 4.2 0 0 1 0 8.4H7.4l1.4-2.2h2.9a2 2 0 0 0 0-4H4.9Z"),
        .init(key: "grubhub", name: "Grubhub", host: "(^|\\.)grubhub\\.com$", background: "#FF8000", foreground: "#FFFFFF", letter: "g"),
        .init(key: "seamless", name: "Seamless", host: "(^|\\.)seamless\\.com$", background: "#1D80D9", foreground: "#FFFFFF", letter: "S"),
        .init(key: "postmates", name: "Postmates", host: "(^|\\.)postmates\\.com$", background: "#1C1C1C", foreground: "#FFFFFF", letter: "P"),
        .init(key: "deliveroo", name: "Deliveroo", host: "(^|\\.)deliveroo\\.[a-z.]+$", background: "#00CCBC", foreground: "#FFFFFF", letter: "D"),
        .init(key: "justeat", name: "Just Eat", host: "(^|\\.)just-eat\\.[a-z.]+$", background: "#FF8000", foreground: "#FFFFFF", letter: "J"),
    ]

    static func named(_ key: String) -> BookingBrand? {
        all.first { $0.key == key }
    }

    /// The brand whose site a URL is on.
    static func of(url raw: String) -> BookingBrand? {
        guard let host = URL(string: raw)?.host()?.lowercased() else { return nil }
        return all.first { brand in brand.host.map { RegexMatch.groups($0, host) != nil } ?? false }
    }
}
