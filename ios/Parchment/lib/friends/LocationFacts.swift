import Foundation
import ParchmentKit

/// The detail page's location block (20d): accuracy, altitude, speed, heading and battery, each only when known.
nonisolated enum LocationFacts {
    struct Fact: Equatable {
        var label: String
        var value: String
        var symbol: String?
    }

    static let movingSpeed = 0.5

    static func rows(_ data: LocationData, units: UnitSystem, locale: Locale = .current) -> [Fact] {
        var facts: [Fact] = []
        if let accuracy = data.accuracy {
            facts.append(Fact(label: t("friends.detail.accuracy"), value: t("friends.map.accuracy", ["meters": Int(accuracy.rounded())])))
        }
        if let altitude = data.altitude, altitude != 0 {
            let value = units == .imperial ? Measurement(value: altitude, unit: UnitLength.meters).converted(to: .feet)
                : Measurement(value: altitude, unit: UnitLength.meters)
            facts.append(Fact(label: t("friends.detail.altitude"),
                              value: value.formatted(.measurement(width: .abbreviated, usage: .asProvided, numberFormatStyle: .number.precision(.fractionLength(0))).locale(locale))))
        }
        if let speed = data.speed {
            let value: String
            if speed > movingSpeed {
                let measured = Measurement(value: speed, unit: UnitSpeed.metersPerSecond)
                    .converted(to: units == .imperial ? .milesPerHour : .kilometersPerHour)
                value = measured.formatted(.measurement(width: .abbreviated, usage: .asProvided, numberFormatStyle: .number.precision(.fractionLength(0))).locale(locale))
            } else {
                value = t("friends.detail.stationary")
            }
            facts.append(Fact(label: t("friends.detail.speed"), value: value))
        }
        if let heading = data.heading {
            facts.append(Fact(label: t("friends.detail.heading"), value: "\(Int(heading.rounded()))°"))
        }
        if let battery = data.battery {
            facts.append(Fact(label: t("friends.detail.battery"), value: (battery).formatted(.percent.precision(.fractionLength(0)).locale(locale)),
                              symbol: data.batteryCharging == true ? "battery.100.bolt" : "battery.100"))
        }
        return facts
    }
}

extension Array {
    func chunked(_ size: Int) -> [[Element]] {
        stride(from: 0, to: count, by: size).map { Array(self[$0..<Swift.min($0 + size, count)]) }
    }
}
