import Foundation

/// `LocationData`: the plaintext inside every friend share. Unknown values are left out, never written as null.
public nonisolated struct LocationData: Equatable, Sendable {
    public var lat: Double
    public var lng: Double
    public var accuracy: Double?
    public var altitude: Double?
    public var altitudeAccuracy: Double?
    public var heading: Double?
    /// Metres per second.
    public var speed: Double?
    /// Epoch milliseconds.
    public var timestamp: Double
    /// 0–1.
    public var battery: Double?
    public var batteryCharging: Bool?
    /// Share arrival (31o): sent only to the friends the user chose for the trip.
    public var arrival: SharedArrival?

    public var coordinates: Coordinates { Coordinates(lat: lat, lng: lng) }

    /// The web's field order.
    public var jsonText: String {
        JSONText.object([
            ("lat", .number(lat)), ("lng", .number(lng)), ("accuracy", accuracy.map(JSONValue.number)),
            ("altitude", altitude.map(JSONValue.number)), ("altitudeAccuracy", altitudeAccuracy.map(JSONValue.number)),
            ("heading", heading.map(JSONValue.number)), ("speed", speed.map(JSONValue.number)), ("timestamp", .number(timestamp)),
            ("battery", battery.map(JSONValue.number)), ("batteryCharging", batteryCharging.map(JSONValue.bool)),
            ("arrival", arrival.map { arrival in
                .object(["name": .string(arrival.destination), "at": .number((arrival.arrivesAt.timeIntervalSince1970 * 1000).rounded()),
                         "arrived": .bool(arrival.arrived)])
            }),
        ])
    }

    /// `isValidLocationData`: finite coordinates on the globe and a finite timestamp, or nothing.
    public init?(json text: String) {
        guard let value = try? JSONValue(text: text), let lat = value["lat"]?.numberValue, let lng = value["lng"]?.numberValue,
              let timestamp = value["timestamp"]?.numberValue,
              lat.isFinite, lng.isFinite, timestamp.isFinite, (-90...90).contains(lat), (-180...180).contains(lng)
        else { return nil }
        self.init(lat: lat, lng: lng, accuracy: value["accuracy"]?.numberValue, altitude: value["altitude"]?.numberValue,
                  altitudeAccuracy: value["altitudeAccuracy"]?.numberValue, heading: value["heading"]?.numberValue,
                  speed: value["speed"]?.numberValue, timestamp: timestamp, battery: value["battery"]?.numberValue,
                  batteryCharging: value["batteryCharging"]?.boolValue)
        if let arrival = value["arrival"], let name = arrival["name"]?.stringValue, let at = arrival["at"]?.numberValue, at.isFinite {
            self.arrival = SharedArrival(destination: name, arrivesAt: Date(timeIntervalSince1970: at / 1000),
                                         arrived: arrival["arrived"]?.boolValue ?? false)
        }
    }

    public init(lat: Double, lng: Double, accuracy: Double? = nil, altitude: Double? = nil, altitudeAccuracy: Double? = nil,
                heading: Double? = nil, speed: Double? = nil, timestamp: Double, battery: Double? = nil, batteryCharging: Bool? = nil,
                arrival: SharedArrival? = nil) {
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
        self.arrival = arrival
    }
}
