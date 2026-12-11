import Foundation

/// A saved place Want to go may suggest: where it is, its photo in the App Group, and when it's open over the next week.
public nonisolated struct WantToGoPlace: Codable, Hashable, Sendable, Identifiable {
    public struct Span: Codable, Hashable, Sendable {
        public var start: Date
        public var end: Date

        public init(start: Date, end: Date) {
            self.start = start
            self.end = end
        }
    }

    public var id: String
    public var name: String
    public var path: String
    public var coordinates: Coordinates
    /// The photo's file name in the App Group.
    public var photo: String?
    public var open: [Span]

    public init(id: String, name: String, path: String, coordinates: Coordinates, photo: String? = nil, open: [Span]) {
        self.id = id
        self.name = name
        self.path = path
        self.coordinates = coordinates
        self.photo = photo
        self.open = open
    }
}

/// A suggestion: the place, when it closes (nil when it doesn't today), and how far a walk it is.
public nonisolated struct WantToGoPick: Hashable, Sendable, Identifiable {
    public var id: String { place.id }
    public var place: WantToGoPlace
    public var closes: Date?
    public var walk: TimeInterval?
}

/// Want to go: saved places open now and close by, from the list the user keeps of places to try.
public nonisolated enum WantToGo {
    /// A place closing within this isn't worth setting out for.
    public static let closingSoon: TimeInterval = 30 * 60
    /// Walking pace for "12 min walk".
    public static let walkSpeed = 1.3
    /// Further than this isn't close.
    public static let maxDistance: Double = 5_000

    private static let listWords = ["want", "wish", "to do", "todo", "to-do", "try", "visit", "bucket", "quiero", "pendiente"]
    private static let listIcons: Set<String> = ["ListTodo", "ListChecks", "ClipboardList", "Flag", "Bookmark", "Sparkles", "Star", "flag", "star"]

    /// The list Want to go draws from: one named or iconned as a to-do list, else the largest.
    public static func collection<C>(_ collections: [C], name: (C) -> String, icon: (C) -> String?, count: (C) -> Int) -> C? {
        let named = collections.first { c in
            let words = name(c).lowercased()
            return listWords.contains { words.contains($0) }
        }
        return named ?? collections.first { icon($0).map(listIcons.contains) ?? false }
            ?? collections.filter { count($0) > 0 }.max { count($0) < count($1) }
    }

    /// When a place is open over the next `days`, from its weekly hours (0 = Sunday, "HH:mm") in its own zone. A close at
    /// or before the open runs past midnight.
    public static func spans(_ weekly: [(day: Int, open: String, close: String)], timeZone: TimeZone, from now: Date, days: Int = 7) -> [WantToGoPlace.Span] {
        var calendar = Calendar(identifier: .gregorian)
        calendar.timeZone = timeZone
        let today = calendar.startOfDay(for: now)
        let minutes = { (text: String) -> Int? in
            let parts = text.split(separator: ":").compactMap { Int($0) }
            return parts.count >= 2 ? parts[0] * 60 + parts[1] : nil
        }
        return (-1..<days).flatMap { offset -> [WantToGoPlace.Span] in
            guard let date = calendar.date(byAdding: .day, value: offset, to: today) else { return [] }
            let weekday = calendar.component(.weekday, from: date) - 1
            return weekly.filter { $0.day == weekday }.compactMap { hours in
                guard let open = minutes(hours.open), let close = minutes(hours.close),
                      let start = calendar.date(byAdding: .minute, value: open, to: date),
                      let end = calendar.date(byAdding: .minute, value: close <= open ? close + 24 * 60 : close, to: date)
                else { return nil }
                return WantToGoPlace.Span(start: start, end: end)
            }
        }
        .filter { $0.end > now }
        .sorted { $0.start < $1.start }
    }

    /// Open now, not closing within half an hour, and within reach: nearest first, then the one open longest.
    public static func picks(_ places: [WantToGoPlace], here: Coordinates?, now: Date) -> [WantToGoPick] {
        places.compactMap { place -> WantToGoPick? in
            guard let span = place.open.first(where: { $0.start <= now && $0.end > now }), span.end.timeIntervalSince(now) > closingSoon else { return nil }
            let distance = here.map { place.coordinates.meters(to: $0) }
            if let distance, distance > maxDistance { return nil }
            let closes = place.open.first { $0.start <= span.end && $0.end > span.end }.map(\.end) ?? span.end
            return WantToGoPick(place: place, closes: closes.timeIntervalSince(now) > 24 * 3600 ? nil : closes, walk: distance.map { $0 / walkSpeed })
        }
        .stableSorted(by: { a, b in
            switch (a.walk, b.walk) {
            case let (x?, y?) where abs(x - y) > 60: return x < y
            default: return (a.closes ?? .distantFuture) > (b.closes ?? .distantFuture)
            }
        })
    }
}
