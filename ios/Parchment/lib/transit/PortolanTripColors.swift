import Foundation
import ParchmentKit

/// Where the planner's lines take their curated colours from the pyramid that covers them.
nonisolated extension PortolanBullets {
    /// Where a transit segment boards, which picks the pyramid its line is curated in.
    static func boardingPoint(_ segment: TimelineSegment) -> Coordinates? {
        guard segment.mode == "transit", let location = segment.transitDetails?["departureStop"]?["location"],
              let lat = location["lat"]?.numberValue, let lng = location["lng"]?.numberValue
        else { return nil }
        return Coordinates(lat: lat, lng: lng)
    }

    /// `withCuratedLineColors`: each line and interchangeable route takes the curated colour where `bullet` knows it;
    /// names stay the feed's own.
    static func curatedColors(_ trip: TripOption,
                              bullet: @escaping (_ routeId: String, _ at: Coordinates, _ type: RouteType.Value?, _ name: String?) -> PortolanBullet?) -> TripOption {
        var trip = trip
        trip.segments = trip.segments.map { segment in
            guard let at = boardingPoint(segment) else { return segment }
            var segment = segment
            let type = RouteType.Value(planner: segment.routeType)
            let curated = { (id: String?, name: String?) -> PortolanBullet? in
                id.flatMap { bullet(localId($0), at, type, name) }.flatMap { $0.color == nil ? nil : $0 }
            }
            if let own = curated(segment.transitDetails?["route"]?["id"]?.stringValue, segment.lineName) {
                segment.lineColor = own.color
                segment.lineTextColor = nil
                segment.lineShape = own.shape
            }
            if case .object(var details)? = segment.transitDetails, case .array(let options)? = details["routeOptions"] {
                details["routeOptions"] = .array(options.map { option in
                    guard case .object(var fields) = option,
                          let own = curated(fields["id"]?.stringValue, fields["shortName"]?.stringValue) else { return option }
                    fields["color"] = own.color.map(JSONValue.string) ?? .null
                    fields["textColor"] = .null
                    fields["shape"] = own.shape.map(JSONValue.string) ?? .null
                    return .object(fields)
                })
                segment.transitDetails = .object(details)
            }
            return segment
        }
        return trip
    }
}
