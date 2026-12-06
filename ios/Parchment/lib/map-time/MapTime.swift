import Foundation

/// The time slider's units, from the web's `map-time.ts`. Days are Monday-first, as Portolan's masks are.
nonisolated enum MapTime {
    static let stepMinutes = 5
    static let maxMinutes = 24 * 60 - stepMinutes

    /// Minutes since local midnight.
    static func minutesOfDay(_ date: Date, calendar: Calendar = .current) -> Int {
        let parts = calendar.dateComponents([.hour, .minute], from: date)
        return (parts.hour ?? 0) * 60 + (parts.minute ?? 0)
    }

    /// Monday is 0.
    static func weekdayIndex(_ date: Date, calendar: Calendar = .current) -> Int {
        (calendar.component(.weekday, from: date) + 5) % 7
    }

    /// The next occurrence of `day` at `minutes` past midnight, counted from `from`.
    static func dateAtDaySlot(_ day: Int, minutes: Int, from: Date = .now, calendar: Calendar = .current) -> Date {
        let delta = (day - weekdayIndex(from, calendar: calendar) + 7) % 7
        let start = calendar.startOfDay(for: from)
        let shifted = calendar.date(byAdding: .day, value: delta, to: start) ?? start
        return calendar.date(bySettingHour: minutes / 60, minute: minutes % 60, second: 0, of: shifted) ?? shifted
    }
}

/// A built-in layer whose drawing changes with the time it is given (`temporal-layers.ts`).
nonisolated struct TemporalLayer: Decodable, Equatable, Sendable {
    var groupId: String
    /// Appearances that read the time; nil means every appearance does.
    var appearances: [String]?
}

nonisolated enum TemporalLayers {
    /// The temporal layers showing in a way that reads the time, in declaration order.
    static func activeIds(
        _ layers: [TemporalLayer],
        isVisible: (String) -> Bool,
        appearanceOf: (String) -> String?
    ) -> [String] {
        layers.filter { layer in
            guard isVisible(layer.groupId) else { return false }
            guard let appearances = layer.appearances else { return true }
            return appearanceOf(layer.groupId).map(appearances.contains) ?? false
        }
        .map(\.groupId)
    }
}
