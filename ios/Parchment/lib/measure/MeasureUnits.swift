import Foundation
import ParchmentKit

/// The panel's units (`useMeasureUnits`): its own metric or imperial switch, a unit to suit the magnitude, and a tap
/// on a value stepping through the rest.
nonisolated struct MeasureUnits: Equatable, Sendable {
    var system: UnitSystem {
        didSet { if system != oldValue { resetCycling() } }
    }
    private var distanceIndex: Int?
    private var areaIndex: Int?

    init(system: UnitSystem) {
        self.system = system
    }

    private mutating func resetCycling() {
        distanceIndex = nil
        areaIndex = nil
    }

    /// Nil for zero, so callers can show a placeholder instead of "0 m".
    func distance(_ meters: Double, locale: Locale = .current) -> String? {
        guard meters != 0 else { return nil }
        guard let distanceIndex else { return Measure.formatDistance(meters, system, locale: locale) }
        let units = Measure.distanceUnits(system)
        return Measure.formatDistance(meters, in: units[min(distanceIndex, units.count - 1)], locale: locale)
    }

    func area(_ squareMeters: Double, locale: Locale = .current) -> String? {
        guard squareMeters != 0 else { return nil }
        guard let areaIndex else { return Measure.formatArea(squareMeters, system, locale: locale) }
        let units = Measure.areaUnits(system)
        return Measure.formatArea(squareMeters, in: units[min(areaIndex, units.count - 1)], locale: locale)
    }

    /// The first tap adopts the unit being shown, so the value doesn't jump before it steps.
    mutating func cycleDistance(_ meters: Double) {
        let current = distanceIndex ?? Measure.smartDistanceIndex(meters, system)
        distanceIndex = (current + 1) % Measure.distanceUnits(system).count
    }

    mutating func cycleArea(_ squareMeters: Double) {
        let current = areaIndex ?? Measure.smartAreaIndex(squareMeters, system)
        areaIndex = (current + 1) % Measure.areaUnits(system).count
    }
}
