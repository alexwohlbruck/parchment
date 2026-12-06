import Foundation

/// Like the web's `useUnits().formatDistance`: whole metres below 1 km, then km to one decimal; whole feet
/// below 528 ft, then miles to one decimal.
nonisolated enum DistanceFormat {
    static func format(meters: Double, metric: Bool, locale: Locale = .current) -> String {
        let measurement: Measurement<UnitLength>
        let digits: Int
        if metric {
            (measurement, digits) = meters < 1000
                ? (Measurement(value: meters.rounded(), unit: .meters), 0)
                : (Measurement(value: meters / 1000, unit: .kilometers), 1)
        } else {
            let feet = meters * 3.28084
            (measurement, digits) = feet < 528
                ? (Measurement(value: feet.rounded(), unit: .feet), 0)
                : (Measurement(value: meters / 1609.344, unit: .miles), 1)
        }
        return measurement.formatted(.measurement(width: .abbreviated, usage: .asProvided,
                                                  numberFormatStyle: .number.precision(.fractionLength(digits)))
            .locale(locale))
    }

    /// The device's measurement system, until the app has a units setting.
    static var usesMetric: Bool { Locale.current.measurementSystem == .metric }
}
