import Foundation
import ParchmentKit

/// The CarPlay Dashboard's shortcuts (14h-c): Home and Work, else the first frequents, each with its drive time once
/// known.
nonisolated enum CarDashboard {
    /// The dashboard shows at most two.
    static let maxShortcuts = 2

    struct Shortcut: Equatable, Sendable {
        var place: CarPlace
        var subtitle: String?
        var symbol: String
    }

    /// `frequents` in the Places list's order (Home, Work, School, custom); `driveTimes` in seconds by place id.
    static func shortcuts(_ frequents: [CarPlace], driveTimes: [String: Double]) -> [Shortcut] {
        frequents.prefix(maxShortcuts).map { place in
            Shortcut(place: place,
                     subtitle: driveTimes[place.id].map { t("guidance.car.driveTime", ["duration": DurationFormat.long($0)]) },
                     symbol: FrequentEntity.symbol(place.frequent?.rawValue ?? ""))
        }
    }
}
