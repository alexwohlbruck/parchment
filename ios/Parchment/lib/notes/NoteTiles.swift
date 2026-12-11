import Foundation

/// `note-tiles.ts`: the world in half-degree tiles, so each viewport fetches only the notes it hasn't seen.
nonisolated enum NoteTiles {
    struct Bbox: Equatable, Sendable {
        var west: Double, south: Double, east: Double, north: Double

        var area: Double { abs(east - west) * abs(north - south) }

        func contains(lat: Double, lng: Double) -> Bool {
            lng >= west && lng <= east && lat >= south && lat <= north
        }
    }

    static let size = 0.5
    /// OSM refuses larger boxes; past this the layer shows nothing.
    static let maxArea = 25.0

    static func string(_ bbox: Bbox) -> String {
        [bbox.west, bbox.south, bbox.east, bbox.north].map(number).joined(separator: ",")
    }

    static func tiles(for bbox: Bbox) -> [String] {
        let minX = Int((bbox.west / size).rounded(.down)), maxX = Int((bbox.east / size).rounded(.down))
        let minY = Int((bbox.south / size).rounded(.down)), maxY = Int((bbox.north / size).rounded(.down))
        guard minX <= maxX, minY <= maxY else { return [] }
        return (minX...maxX).flatMap { x in (minY...maxY).map { "\(x):\($0)" } }
    }

    static func bbox(ofTile tile: String) -> Bbox? {
        let parts = tile.split(separator: ":").compactMap { Int($0) }
        guard parts.count == 2 else { return nil }
        let x = Double(parts[0]), y = Double(parts[1])
        return Bbox(west: x * size, south: y * size, east: (x + 1) * size, north: (y + 1) * size)
    }

    private static func number(_ value: Double) -> String {
        value == value.rounded() ? String(Int(value)) : String(value)
    }
}
