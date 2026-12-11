import CoreGraphics
import Foundation
import ParchmentKit

/// `StreetImageryPreview` (`server/src/types/place-widget.types.ts`): the nearest Mapillary image to a point.
nonisolated struct StreetImageryPreview: Decodable, Equatable, Sendable {
    var imageId: String
    var thumbUrl: String
    var isPano: Bool
    var capturedAt: Double?
    var compassAngle: Double?
    var lat: Double
    var lng: Double
    var distanceMeters: Double?

    var point: Coordinates { Coordinates(lat: lat, lng: lng) }
}

/// One Mapillary image's Graph fields.
nonisolated struct StreetImage: Decodable, Equatable, Sendable {
    var id: String
    var cameraType: String?
    var cameraParameters: [Double]?
    var width: Double?
    var height: Double?
    var compassAngle: Double?
    var computedCompassAngle: Double?
    var computedRotation: [Double]?
    var geometry: Coordinates?
    var computedGeometry: Coordinates?
    var capturedAt: Double?
    var creator: String?
    var sequence: String?
    var isPano: Bool?
    var thumb1024: URL?
    var thumb2048: URL?
    var thumbOriginal: URL?

    /// SfM-corrected where Mapillary has it.
    var position: Coordinates? { computedGeometry ?? geometry }
    var heading: Double? { computedCompassAngle ?? compassAngle }
}

extension StreetImage {
    private enum Keys: String, CodingKey {
        case id, width, height, geometry, sequence, creator
        case cameraType = "camera_type", cameraParameters = "camera_parameters", compassAngle = "compass_angle"
        case computedCompassAngle = "computed_compass_angle", computedRotation = "computed_rotation"
        case computedGeometry = "computed_geometry", capturedAt = "captured_at", isPano = "is_pano"
        case thumb1024 = "thumb_1024_url", thumb2048 = "thumb_2048_url", thumbOriginal = "thumb_original_url"
    }

    private struct Point: Decodable { var coordinates: [Double] }
    private struct Creator: Decodable { var username: String? }

    nonisolated init(from decoder: Decoder) throws {
        let c = try decoder.container(keyedBy: Keys.self)
        let point = { (key: Keys) -> Coordinates? in
            (try? c.decode(Point.self, forKey: key)).flatMap { $0.coordinates.count >= 2 ? Coordinates(lat: $0.coordinates[1], lng: $0.coordinates[0]) : nil }
        }
        id = try c.decode(String.self, forKey: .id)
        cameraType = try? c.decode(String.self, forKey: .cameraType)
        cameraParameters = try? c.decode([Double].self, forKey: .cameraParameters)
        width = try? c.decode(Double.self, forKey: .width)
        height = try? c.decode(Double.self, forKey: .height)
        compassAngle = try? c.decode(Double.self, forKey: .compassAngle)
        computedCompassAngle = try? c.decode(Double.self, forKey: .computedCompassAngle)
        computedRotation = try? c.decode([Double].self, forKey: .computedRotation)
        geometry = point(.geometry)
        computedGeometry = point(.computedGeometry)
        capturedAt = try? c.decode(Double.self, forKey: .capturedAt)
        creator = (try? c.decode(Creator.self, forKey: .creator))?.username
        sequence = try? c.decode(String.self, forKey: .sequence)
        isPano = try? c.decode(Bool.self, forKey: .isPano)
        thumb1024 = try? c.decode(URL.self, forKey: .thumb1024)
        thumb2048 = try? c.decode(URL.self, forKey: .thumb2048)
        thumbOriginal = try? c.decode(URL.self, forKey: .thumbOriginal)
    }
}

/// A spatial neighbour for tap-to-move.
nonisolated struct StreetNeighbour: Equatable, Sendable {
    var id: String
    var position: Coordinates
}

/// `Pegman` (`types/map.types.ts`): where street view stands on the map, which way it looks and how wide.
nonisolated struct Pegman: Equatable, Sendable {
    var position: Coordinates
    var bearing: Double
    var fov: Double
}

/// `ControlVisibility`, with the web's raw values.
nonisolated enum ControlVisibility: String, Codable, Sendable {
    case always
    case whileActive = "while-active"
    case never
}

/// Every way into street view ends here (`click:mapillary-image`): an image, where it is, and what to face.
nonisolated struct StreetViewRequest: Equatable, Sendable {
    var imageId: String
    var position: Coordinates?
    var target: Coordinates?
}

/// The peek street view opened from: its frame on screen and its thumbnail, which the imagery grows out of.
nonisolated struct StreetPeekOrigin: Equatable, Sendable {
    var frame: CGRect
    var thumbUrl: String
}
