import Foundation
import ParchmentKit

/// What the tool bar can arm: the drawing tools and the eraser (`CanvasTool`).
nonisolated enum CanvasTool: String, Sendable, CaseIterable, Hashable {
    case pin, line, route, polygon, rectangle, circle, isochrone, doodle, text, note, erase

    /// The tool that draws, or nil for the eraser.
    var drawing: AnnotationTool? { AnnotationTool(rawValue: rawValue) }

    init(_ tool: AnnotationTool) { self = CanvasTool(rawValue: tool.rawValue)! }
}

/// `annotation-tools.ts`: how many taps each tool takes and whether it finishes itself.
nonisolated enum AnnotationTools {
    /// `TOOL_AUTOCOMPLETES`: pins, rectangles, circles, text and notes finish on their own.
    static func autocompletes(_ tool: AnnotationTool) -> Bool {
        switch tool {
        case .pin, .rectangle, .circle, .text, .note: true
        case .line, .route, .polygon, .isochrone, .doodle: false
        }
    }

    static func isComplete(_ tool: AnnotationTool, _ count: Int) -> Bool { count >= tool.minimum }

    /// What Add point does at the crosshair (`crosshairAction`), named on the button.
    enum CrosshairAction: Equatable { case addPoint, close, setCenter, setRadius, startHere }

    static func crosshairAction(_ tool: AnnotationTool, placed: Int, closes: Bool) -> CrosshairAction {
        switch tool {
        case .polygon where closes: .close
        case .circle: placed == 0 ? .setCenter : .setRadius
        case .isochrone: .startHere
        default: .addPoint
        }
    }

    /// `createAnnotation`: a fresh mark from a tool, its taps and the tool's style; a circle keeps its radius.
    static func create(_ tool: AnnotationTool, _ positions: [[Double]], style: DrawStyle = [:], routed: JSONValue? = nil,
                       id: String = CanvasBody.newId("an")) -> CanvasAnnotation {
        var json: [String: JSONValue] = [
            "id": .string(id), "tool": .string(tool.rawValue),
            "positions": .array(positions.map { .array($0.map(JSONValue.number)) }),
            "color": .string(tool == .note ? AnnotationStyle.defaultNoteColor : AnnotationStyle.defaultColor),
        ]
        for (key, value) in CanvasDrawStyle.patch(tool, style) { json[key] = value }
        if tool == .route, let routed { json["routed"] = routed }
        if tool == .circle, positions.count >= 2 {
            json["radiusMeters"] = .number(AnnotationGeometry.distance(positions[0], positions[1]))
            json["positions"] = .array([.array(positions[0].map(JSONValue.number))])
        }
        return CanvasAnnotation(json)
    }
}

/// `annotation-geometry.ts`: Shift constraints, freehand tidying and Mercator interpolation, on turf's sphere.
nonisolated enum AnnotationGeometry {
    private static let earthRadius = 6_371_008.8
    private static let mercatorRadius = 6_378_137.0
    static let doodleTolerance = 0.00002
    private static let snapDegrees = 15.0

    /// turf's `distance` in metres.
    static func distance(_ a: [Double], _ b: [Double]) -> Double {
        let rad = Double.pi / 180
        let dLat = (b[1] - a[1]) * rad, dLng = (b[0] - a[0]) * rad
        let h = pow(sin(dLat / 2), 2) + pow(sin(dLng / 2), 2) * cos(a[1] * rad) * cos(b[1] * rad)
        return 2 * atan2(sqrt(h), sqrt(1 - h)) * earthRadius
    }

    /// turf's `bearing` in degrees, -180 to 180.
    static func bearing(_ a: [Double], _ b: [Double]) -> Double {
        let rad = Double.pi / 180
        let lat1 = a[1] * rad, lat2 = b[1] * rad, dLng = (b[0] - a[0]) * rad
        return atan2(sin(dLng) * cos(lat2), cos(lat1) * sin(lat2) - sin(lat1) * cos(lat2) * cos(dLng)) / rad
    }

    static func destination(_ origin: [Double], meters: Double, bearing: Double) -> [Double] {
        let c = Measure.destination(Coordinates(lat: origin[1], lng: origin[0]), meters: meters, bearing: bearing)
        return [c.lng, c.lat]
    }

    static func mercator(_ p: [Double]) -> (Double, Double) {
        let lat = max(-89.99999, min(89.99999, p[1]))
        return (mercatorRadius * p[0] * .pi / 180, mercatorRadius * log(tan(.pi / 4 + lat * .pi / 360)))
    }

    static func wgs84(_ x: Double, _ y: Double) -> [Double] {
        [x / mercatorRadius * 180 / .pi, (2 * atan(exp(y / mercatorRadius)) - .pi / 2) * 180 / .pi]
    }

    /// A point partway along the edge that is straight in Web Mercator, as the map draws it.
    static func mercatorLerp(_ a: [Double], _ b: [Double], _ t: Double) -> [Double] {
        let (ax, ay) = mercator(a), (bx, by) = mercator(b)
        return wgs84(ax + (bx - ax) * t, ay + (by - ay) * t)
    }

    private static func niceRadius(_ meters: Double) -> Double {
        guard meters > 0 else { return meters }
        let magnitude = pow(10, floor(log10(meters)))
        return [1, 2, 2.5, 5, 10].map { $0 * magnitude }.min { abs($0 - meters) < abs($1 - meters) }!
    }

    private static func snapAlong(_ from: [Double], _ cursor: [Double]) -> [Double] {
        let snapped = (bearing(from, cursor) / snapDegrees).rounded() * snapDegrees
        return destination(from, meters: distance(from, cursor), bearing: snapped)
    }

    /// `constrainPosition`: with Shift held, round angles, squares and round radii.
    static func constrain(_ tool: AnnotationTool, _ positions: [[Double]], _ cursor: [Double]) -> [Double] {
        switch tool {
        case .rectangle where positions.count == 1:
            return snapAlong(positions[0], cursor)
        case .rectangle where positions.count == 2:
            let (ax, ay) = mercator(positions[0]), (bx, by) = mercator(positions[1])
            let length = hypot(bx - ax, by - ay)
            guard length > 0 else { return cursor }
            let nx = -(by - ay) / length, ny = (bx - ax) / length
            let (cx, cy) = mercator(cursor)
            let depth = (cx - bx) * nx + (cy - by) * ny
            let square = (depth == 0 ? 1 : depth.sign == .minus ? -1 : 1) * length
            return wgs84(bx + nx * square, by + ny * square)
        case .circle where positions.count == 1:
            let centre = positions[0]
            return destination(centre, meters: niceRadius(distance(centre, cursor)), bearing: bearing(centre, cursor))
        case .line, .polygon, .route:
            guard let from = positions.last else { return cursor }
            return snapAlong(from, cursor)
        default:
            return cursor
        }
    }

    /// turf's `simplify` with `highQuality`: Douglas–Peucker on planar degrees.
    static func simplify(_ points: [[Double]], tolerance: Double) -> [[Double]] {
        guard points.count > 2 else { return points }
        let squared = tolerance * tolerance
        var keep = [Bool](repeating: false, count: points.count)
        keep[0] = true
        keep[points.count - 1] = true
        func segmentDistance(_ p: [Double], _ a: [Double], _ b: [Double]) -> Double {
            var x = a[0], y = a[1]
            var dx = b[0] - x, dy = b[1] - y
            if dx != 0 || dy != 0 {
                let t = ((p[0] - x) * dx + (p[1] - y) * dy) / (dx * dx + dy * dy)
                if t > 1 { x = b[0]; y = b[1] } else if t > 0 { x += dx * t; y += dy * t }
            }
            dx = p[0] - x
            dy = p[1] - y
            return dx * dx + dy * dy
        }
        func step(_ first: Int, _ last: Int) {
            var max = squared, index = -1
            for i in (first + 1)..<last {
                let d = segmentDistance(points[i], points[first], points[last])
                if d > max { index = i; max = d }
            }
            guard index >= 0 else { return }
            keep[index] = true
            if index - first > 1 { step(first, index) }
            if last - index > 1 { step(index, last) }
        }
        step(0, points.count - 1)
        return points.indices.filter { keep[$0] }.map { points[$0] }
    }

    /// `smoothStroke`: simplified, one pass of Chaikin's corner cutting, then simplified again.
    static func smoothStroke(_ positions: [[Double]]) -> [[Double]] {
        guard positions.count >= 3 else { return positions }
        let simplified = simplify(positions, tolerance: doodleTolerance)
        guard simplified.count >= 3 else { return simplified }
        var smoothed = [simplified[0]]
        for (a, b) in zip(simplified, simplified.dropFirst()) {
            smoothed.append([a[0] + (b[0] - a[0]) * 0.25, a[1] + (b[1] - a[1]) * 0.25])
            smoothed.append([a[0] + (b[0] - a[0]) * 0.75, a[1] + (b[1] - a[1]) * 0.75])
        }
        smoothed.append(simplified[simplified.count - 1])
        return simplify(smoothed, tolerance: doodleTolerance / 2)
    }
}

/// `annotation-nodes.ts`: the handles a committed mark is reshaped by, and the patches they make.
nonisolated enum AnnotationNodes {
    struct Node: Equatable, Hashable {
        enum Kind: Hashable { case vertex, radius, midpoint }
        /// Index into `positions`; a midpoint's is where its new vertex would go; -1 for a circle's radius.
        var index: Int
        var position: [Double]
        var kind: Kind
    }

    static func nodes(_ annotation: CanvasAnnotation) -> [Node] {
        let positions = annotation.positions
        if annotation.tool == .circle, let radius = annotation.radiusMeters, radius > 0 {
            guard let centre = positions.first else { return [] }
            return [Node(index: 0, position: centre, kind: .vertex),
                    Node(index: -1, position: AnnotationGeometry.destination(centre, meters: radius, bearing: 90), kind: .radius)]
        }
        return positions.enumerated().map { Node(index: $0.offset, position: $0.element, kind: .vertex) }
    }

    /// The middle of each edge of a line, route or polygon; a polygon's closing edge too.
    static func midpoints(_ annotation: CanvasAnnotation) -> [Node] {
        let positions = annotation.positions
        guard [.line, .route, .polygon].contains(annotation.tool), positions.count >= 2 else { return [] }
        let edges = annotation.tool == .polygon ? positions.count : positions.count - 1
        return (0..<edges).map { index in
            let from = positions[index], to = positions[(index + 1) % positions.count]
            return Node(index: index + 1, position: midpoint(from, to), kind: .midpoint)
        }
    }

    /// turf's `midpoint`: half the great-circle distance along the bearing.
    static func midpoint(_ a: [Double], _ b: [Double]) -> [Double] {
        AnnotationGeometry.destination(a, meters: AnnotationGeometry.distance(a, b) / 2, bearing: AnnotationGeometry.bearing(a, b))
    }

    static func move(_ annotation: CanvasAnnotation, _ node: Node, to: [Double]) -> CanvasAnnotation {
        var next = annotation
        if node.kind == .radius {
            guard let centre = annotation.positions.first else { return annotation }
            next.set("radiusMeters", .number(AnnotationGeometry.distance(centre, to)))
        } else {
            var positions = annotation.positions
            guard positions.indices.contains(node.index) else { return annotation }
            positions[node.index] = to
            next.positions = positions
        }
        return next
    }

    static func insert(_ annotation: CanvasAnnotation, at index: Int, _ position: [Double]) -> CanvasAnnotation {
        var next = annotation
        var positions = annotation.positions
        positions.insert(position, at: min(max(index, 0), positions.count))
        next.positions = positions
        return next
    }

    /// Nil when taking the vertex out would leave fewer than the tool needs.
    static func remove(_ annotation: CanvasAnnotation, at index: Int) -> CanvasAnnotation? {
        guard annotation.positions.count > annotation.tool.minimum, annotation.positions.indices.contains(index) else { return nil }
        var next = annotation
        var positions = annotation.positions
        positions.remove(at: index)
        next.positions = positions
        return next
    }

    /// The whole mark moved by one offset, its route path and travel-time area with it.
    static func translate(_ annotation: CanvasAnnotation, from: [Double], to: [Double]) -> CanvasAnnotation {
        let dLng = to[0] - from[0], dLat = to[1] - from[1]
        func shift(_ p: [Double]) -> [Double] { [p[0] + dLng, p[1] + dLat] + p.dropFirst(2) }
        var next = annotation
        next.positions = annotation.positions.map(shift)
        if let geometry = annotation.routedGeometry, var routed = annotation.json["routed"]?.objectValue {
            routed["geometry"] = .array(geometry.map { .array(shift($0).map(JSONValue.number)) })
            next.set("routed", .object(routed))
        }
        if let rings = annotation.isochroneRings, var isochrone = annotation.json["isochrone"]?.objectValue {
            isochrone["geometry"] = .array(rings.map { .array($0.map { .array(shift($0).map(JSONValue.number)) }) })
            next.set("isochrone", .object(isochrone))
        }
        return next
    }
}
