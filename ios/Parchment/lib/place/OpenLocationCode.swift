import Foundation

/// Open Location Code (plus code) encoding, after the reference implementation's integer algorithm.
nonisolated enum OpenLocationCode {
    private static let alphabet = Array("23456789CFGHJMPQRVWX")
    private static let separator: Character = "+"
    private static let separatorPosition = 8
    private static let padding: Character = "0"
    private static let pairCodeLength = 10
    private static let gridCodeLength = 5
    private static let maxDigitCount = 15
    private static let gridColumns: Int64 = 4
    private static let gridRows: Int64 = 5
    private static let encodingBase: Int64 = 20
    private static let finalLatPrecision: Int64 = 8000 * 3125
    private static let finalLngPrecision: Int64 = 8000 * 1024

    static func encode(latitude: Double, longitude: Double, length: Int = 10) -> String {
        let (lat, lng) = integers(latitude: latitude, longitude: longitude)
        return encode(latInt: lat, lngInt: lng, length: length)
    }

    static func integers(latitude: Double, longitude: Double) -> (Int64, Int64) {
        let latRange = 2 * 90 * finalLatPrecision
        var lat = Int64(scaled(latitude, finalLatPrecision)) + 90 * finalLatPrecision
        lat = min(max(lat, 0), latRange - 1)
        let lngRange = 2 * 180 * finalLngPrecision
        var lng = Int64(scaled(longitude, finalLngPrecision)) + 180 * finalLngPrecision
        lng = ((lng % lngRange) + lngRange) % lngRange
        return (lat, lng)
    }

    /// Rounded to 6 decimals before flooring, as the reference does, so float error can't drop a cell.
    private static func scaled(_ degrees: Double, _ precision: Int64) -> Double {
        ((degrees * Double(precision) * 1e6).rounded() / 1e6).rounded(.down)
    }

    static func encode(latInt: Int64, lngInt: Int64, length: Int) -> String {
        let length = min(max(length, 2), maxDigitCount)
        var lat = latInt, lng = lngInt
        var code: [Character] = []
        if length > pairCodeLength {
            for _ in 0..<(maxDigitCount - pairCodeLength) {
                let index = (lat % gridRows) * gridColumns + lng % gridColumns
                code.insert(alphabet[Int(index)], at: 0)
                lat /= gridRows
                lng /= gridColumns
            }
        } else {
            lat /= 3125
            lng /= 1024
        }
        for _ in 0..<(pairCodeLength / 2) {
            code.insert(alphabet[Int(lng % encodingBase)], at: 0)
            code.insert(alphabet[Int(lat % encodingBase)], at: 0)
            lat /= encodingBase
            lng /= encodingBase
        }
        code.insert(separator, at: separatorPosition)
        if length >= separatorPosition { return String(code.prefix(length + 1)) }
        return String(code.prefix(length)) + String(repeating: padding, count: separatorPosition - length) + String(separator)
    }
}
