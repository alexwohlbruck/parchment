import Foundation
import ParchmentKit

/// `LocationData`: the plaintext inside every friend share. Unknown values are left out, never written as null.
nonisolated struct LocationData: Equatable, Sendable {
    var lat: Double
    var lng: Double
    var accuracy: Double?
    var altitude: Double?
    var altitudeAccuracy: Double?
    var heading: Double?
    /// Metres per second.
    var speed: Double?
    /// Epoch milliseconds.
    var timestamp: Double
    /// 0–1.
    var battery: Double?
    var batteryCharging: Bool?

    var coordinates: Coordinates { Coordinates(lat: lat, lng: lng) }

    /// The web's field order.
    var jsonText: String {
        JSONText.object([
            ("lat", .number(lat)), ("lng", .number(lng)), ("accuracy", accuracy.map(JSONValue.number)),
            ("altitude", altitude.map(JSONValue.number)), ("altitudeAccuracy", altitudeAccuracy.map(JSONValue.number)),
            ("heading", heading.map(JSONValue.number)), ("speed", speed.map(JSONValue.number)), ("timestamp", .number(timestamp)),
            ("battery", battery.map(JSONValue.number)), ("batteryCharging", batteryCharging.map(JSONValue.bool)),
        ])
    }

    /// `isValidLocationData`: finite coordinates on the globe and a finite timestamp, or nothing.
    init?(json text: String) {
        guard let value = try? JSONValue(text: text), let lat = value["lat"]?.numberValue, let lng = value["lng"]?.numberValue,
              let timestamp = value["timestamp"]?.numberValue,
              lat.isFinite, lng.isFinite, timestamp.isFinite, (-90...90).contains(lat), (-180...180).contains(lng)
        else { return nil }
        self.init(lat: lat, lng: lng, accuracy: value["accuracy"]?.numberValue, altitude: value["altitude"]?.numberValue,
                  altitudeAccuracy: value["altitudeAccuracy"]?.numberValue, heading: value["heading"]?.numberValue,
                  speed: value["speed"]?.numberValue, timestamp: timestamp, battery: value["battery"]?.numberValue,
                  batteryCharging: value["batteryCharging"]?.boolValue)
    }

    init(lat: Double, lng: Double, accuracy: Double? = nil, altitude: Double? = nil, altitudeAccuracy: Double? = nil,
         heading: Double? = nil, speed: Double? = nil, timestamp: Double, battery: Double? = nil, batteryCharging: Bool? = nil) {
        self.lat = lat
        self.lng = lng
        self.accuracy = accuracy
        self.altitude = altitude
        self.altitudeAccuracy = altitudeAccuracy
        self.heading = heading
        self.speed = speed
        self.timestamp = timestamp
        self.battery = battery
        self.batteryCharging = batteryCharging
    }
}
