import Foundation

/// Like the web's `useUnits().formatDistance`: whole metres below 1 km, then km to one decimal; whole feet
/// below 528 ft, then miles to one decimal.
public nonisolated enum DistanceFormat {
    public static func format(meters: Double, units: UnitSystem, precision: Int = 1, locale: Locale = .current) -> String {
        let measurement: Measurement<UnitLength>
        let digits: Int
        if units == .metric {
            (measurement, digits) = meters < 1000
                ? (Measurement(value: meters.rounded(), unit: .meters), 0)
                : (Measurement(value: meters / 1000, unit: .kilometers), precision)
        } else {
            let feet = meters * 3.28084
            (measurement, digits) = feet < 528
                ? (Measurement(value: feet.rounded(), unit: .feet), 0)
                : (Measurement(value: meters / 1609.344, unit: .miles), precision)
        }
        return measurement.formatted(.measurement(width: .abbreviated, usage: .asProvided,
                                                  numberFormatStyle: .number.precision(.fractionLength(digits)))
            .locale(locale))
    }

    /// `useUnits().formatElevation`: whole metres or whole feet.
    public static func elevation(_ metres: Double, metric: Bool) -> String {
        metric ? "\(Int(metres.rounded())) m" : "\(Int((metres * 3.28084).rounded())) ft"
    }
}
