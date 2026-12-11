import Foundation

/// Port of `keep-until.ts`: areas kept until a local calendar day.
nonisolated enum KeepUntil {
    static func localDay(_ date: Date, calendar: Calendar = .current) -> String {
        let parts = calendar.dateComponents([.year, .month, .day], from: date)
        return String(format: "%04d-%02d-%02d", parts.year ?? 0, parts.month ?? 0, parts.day ?? 0)
    }

    static func addDays(_ date: Date, _ days: Int, calendar: Calendar = .current) -> Date {
        calendar.date(byAdding: .day, value: days, to: calendar.startOfDay(for: date)) ?? date
    }

    /// An area kept until a day stays through the whole of that day.
    static func isExpired(_ keepUntil: String?, now: Date = .now, calendar: Calendar = .current) -> Bool {
        guard let keepUntil else { return false }
        return keepUntil < localDay(now, calendar: calendar)
    }

    /// Noon keeps a `YYYY-MM-DD` on its own day whatever the time zone.
    static func date(_ day: String, calendar: Calendar = .current) -> Date? {
        let parts = day.split(separator: "-").compactMap { Int($0) }
        guard parts.count == 3 else { return nil }
        return calendar.date(from: DateComponents(year: parts[0], month: parts[1], day: parts[2], hour: 12))
    }

    enum Preset: String, CaseIterable, Identifiable {
        case week, month, months3, year

        var id: String { rawValue }

        var days: Int {
            switch self {
            case .week: 7
            case .month: 30
            case .months3: 90
            case .year: 365
            }
        }

        func day(from now: Date = .now) -> String { KeepUntil.localDay(KeepUntil.addDays(now, days)) }
    }
}
