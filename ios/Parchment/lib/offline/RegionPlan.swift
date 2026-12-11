import Foundation

/// Port of `region-plan.ts`: how many tiles and files an area holds, and roughly how many bytes.
nonisolated enum RegionPlan {
    /// Past this many tiles and files a download takes too long and too much space, on every platform.
    static let maxTiles = 30_000

    private static func averageTileBytes(_ kind: OfflineSourceKind) -> Double {
        switch kind {
        case .vector: 45_000
        case .raster: 30_000
        case .rasterDem: 90_000
        }
    }

    private static let averageFileBytes = 40_000.0
    private static let sampleWeight = 0.5
    private static let minTileBytes = 2_000.0
    private static let maxTileBytes = 500_000.0

    struct Plan: Equatable {
        var sources: [OfflineSource]
        var files: [String]
        var total: Int
        var estimatedBytes: Double
        /// A source or file two options share counts toward the first.
        var optionBytes: [String: Double]

        var isTooLarge: Bool { total > RegionPlan.maxTiles }
    }

    /// One tile at `z` from a sample measured at the source's deepest zoom: a tile a zoom out covers four times the
    /// ground and generalises to about twice the size.
    static func scaledTileBytes(_ sample: Double, maxzoom: Int, z: Int) -> Double {
        min(maxTileBytes, max(minTileBytes, sample * sampleWeight * pow(2, Double(maxzoom - z))))
    }

    static func plan(_ bounds: OfflineBounds, options: [OfflineLayerOption], sampledBytes: (OfflineSource) -> Double? = { _ in nil }) -> Plan {
        var seen = Set<String>()
        var sources: [OfflineSource] = []
        var files: [String] = []
        var fileSet = Set<String>()
        var optionBytes: [String: Double] = [:]
        var tiles = 0
        for option in options {
            var bytes = 0.0
            var optionFiles = option.files
            for source in option.sources {
                guard let key = source.tiles.first, !seen.contains(key) else { continue }
                seen.insert(key)
                let zooms = TileMath.countTilesByZoom(source, bounds)
                let count = zooms.reduce(0) { $0 + $1.count }
                guard count > 0 else { continue }
                sources.append(source)
                optionFiles += source.files ?? []
                tiles += count
                let sample = sampledBytes(source)
                for zoom in zooms {
                    let each = sample.map { scaledTileBytes($0, maxzoom: source.maxzoom, z: zoom.z) } ?? averageTileBytes(source.kind)
                    bytes += Double(zoom.count) * each
                }
            }
            for file in optionFiles where !fileSet.contains(file) {
                fileSet.insert(file)
                files.append(file)
                bytes += averageFileBytes
            }
            optionBytes[option.id] = bytes
        }
        return Plan(sources: sources, files: files, total: tiles + files.count,
                    estimatedBytes: optionBytes.values.reduce(0, +), optionBytes: optionBytes)
    }

    /// The URL of the deepest tile under the area's centre (`sampleUrl`).
    static func sampleUrl(_ source: OfflineSource, _ bounds: OfflineBounds) -> String {
        let z = source.maxzoom
        let center = bounds.center
        return TileMath.tileUrl(source.tiles, z: z, x: TileMath.lngToTileX(center.lng, z), y: TileMath.latToTileY(center.lat, z))
    }
}
