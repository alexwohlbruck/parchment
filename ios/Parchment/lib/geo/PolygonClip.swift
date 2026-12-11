import Clipper2
import Foundation

/// Polygon difference through Clipper2, on `[lng, lat]` rings scaled to integers.
nonisolated enum PolygonClip {
    private static let scale = 1e7

    /// `subject` minus `clip`, as polygons with holes; nil when the engine fails.
    static func difference(_ subject: [[[[Double]]]], _ clip: [[[[Double]]]]) -> [[[[Double]]]]? {
        let a = paths(subject), b = paths(clip)
        var out = C2Polygons()
        defer { c2_free(&out) }
        let status = a.xy.withUnsafeBufferPointer { axy in
            a.sizes.withUnsafeBufferPointer { asizes in
                b.xy.withUnsafeBufferPointer { bxy in
                    b.sizes.withUnsafeBufferPointer { bsizes in
                        c2_difference(C2Paths(xy: axy.baseAddress, sizes: asizes.baseAddress, count: a.sizes.count),
                                      C2Paths(xy: bxy.baseAddress, sizes: bsizes.baseAddress, count: b.sizes.count), &out)
                    }
                }
            }
        }
        guard status == 0 else { return nil }
        var polygons: [[[[Double]]]] = []
        var ring = 0, offset = 0
        for p in 0..<out.polygon_count {
            var rings: [[[Double]]] = []
            for _ in 0..<out.polygon_rings[p] {
                let size = out.ring_sizes[ring]
                rings.append((0..<size).map { i in
                    [Double(out.xy[(offset + i) * 2]) / scale, Double(out.xy[(offset + i) * 2 + 1]) / scale]
                })
                offset += size
                ring += 1
            }
            polygons.append(rings)
        }
        return polygons
    }

    private static func paths(_ polygons: [[[[Double]]]]) -> (xy: [Int64], sizes: [Int]) {
        var xy: [Int64] = [], sizes: [Int] = []
        for ring in polygons.joined() {
            let open = ring.count > 1 && ring.first == ring.last ? ring.dropLast() : ring[...]
            for point in open where point.count >= 2 {
                xy.append(Int64((point[0] * scale).rounded()))
                xy.append(Int64((point[1] * scale).rounded()))
            }
            sizes.append(open.filter { $0.count >= 2 }.count)
        }
        return (xy, sizes)
    }
}
