import Foundation

/// Port of `offline-packages.ts`: the data saved beside the tiles so search and directions work offline.
nonisolated enum OfflinePackages {
    /// The server builds a timetable for this many days from the day it is fetched.
    static let timetableDays = 14
    /// A timetable older than this is fetched again when online, so it never runs out.
    static let timetableRefresh: TimeInterval = 5 * 86_400
    /// Building a large area's timetable takes the server a while.
    static let timeout: TimeInterval = 240

    static func url(server: String, kind: OfflinePackageKind, bounds: OfflineBounds) -> String {
        let bbox = [bounds.west, bounds.south, bounds.east, bounds.north].map { String(format: "%.5f", $0) }.joined(separator: ",")
        return "\(server)/offline/\(kind.rawValue)?bbox=\(bbox)"
    }

    /// Bytes per square kilometre, measured on a 10 km square of Manhattan.
    private static func bytesPerKm2(_ kind: OfflinePackageKind) -> Double {
        switch kind {
        case .places: 71_000
        case .timetable: 216_000
        case .streets: 42_000
        }
    }

    static func estimateBytes(_ kinds: [OfflinePackageKind], bounds: OfflineBounds) -> Double {
        let area = TileMath.boundsWidthKm(bounds) * (bounds.north - bounds.south) * 111.32
        return kinds.reduce(0) { $0 + bytesPerKm2($1) * area }
    }

    /// What the Use offline switches save.
    enum Feature: String, CaseIterable, Identifiable, Sendable {
        case search, directions

        var id: String { rawValue }

        var packages: [OfflinePackageKind] {
            switch self {
            case .search: [.places]
            case .directions: [.streets, .timetable]
            }
        }

        var systemImage: String {
            switch self {
            case .search: "magnifyingglass"
            case .directions: "point.topleft.down.to.point.bottomright.curvepath"
            }
        }

        var color: ThemeColor {
            switch self {
            case .search: .coral
            case .directions: .teal
            }
        }
    }

    /// The kinds the switches ask for, in the order they download.
    static func kinds(_ features: Set<Feature>) -> [OfflinePackageKind] {
        let wanted = Set(features.flatMap(\.packages))
        return OfflinePackageKind.allCases.filter(wanted.contains)
    }

    /// `timetableDates`: saved now, through the local day 13 days on.
    static func timetableDates(savedAt: Date, calendar: Calendar = .current) -> (savedAt: String, until: String) {
        (ISO8601DateFormatter().string(from: savedAt), KeepUntil.localDay(KeepUntil.addDays(savedAt, timetableDays - 1, calendar: calendar), calendar: calendar))
    }
}
