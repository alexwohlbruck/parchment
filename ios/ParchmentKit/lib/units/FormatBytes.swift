import Foundation

/// Port of `format-bytes.ts`: decimal steps of 1,000, one fraction digit under 10 MB or GB.
public nonisolated enum FormatBytes {
    private static let units: [UnitInformationStorage] = [.bytes, .kilobytes, .megabytes, .gigabytes]

    public static func format(_ bytes: Double, locale: Locale = .current) -> String {
        var value = bytes
        var unit = 0
        while value >= 1000 && unit < units.count - 1 {
            value /= 1000
            unit += 1
        }
        let formatter = MeasurementFormatter()
        formatter.locale = locale
        formatter.unitOptions = .providedUnit
        formatter.unitStyle = .medium
        formatter.numberFormatter.maximumFractionDigits = value < 10 && unit > 1 ? 1 : 0
        formatter.numberFormatter.minimumFractionDigits = 0
        formatter.numberFormatter.roundingMode = .halfUp
        return formatter.string(from: Measurement(value: value, unit: units[unit]))
    }
}
