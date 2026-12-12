import CoreGraphics
import Foundation

/// Where a north-up map looks: its centre and a fractional zoom. Screen points are relative to the viewport's top left.
public nonisolated struct MapCamera: Equatable, Sendable {
    public static let zoomRange: ClosedRange<Double> = 2...18

    public var center: Coordinates
    public var zoom: Double

    public init(center: Coordinates, zoom: Double) {
        self.center = center
        self.zoom = min(max(zoom, Self.zoomRange.lowerBound), Self.zoomRange.upperBound)
    }

    public var worldSize: Double { WebMercator.worldSize(zoom) }

    public func point(for coordinates: Coordinates, in viewport: CGSize) -> CGPoint {
        let centre = WebMercator.unit(center)
        let target = WebMercator.unit(coordinates)
        let dx = WebMercator.wrappedDeltaX(from: centre.x, to: target.x)
        return CGPoint(x: viewport.width / 2 + dx * worldSize, y: viewport.height / 2 + (target.y - centre.y) * worldSize)
    }

    public func coordinates(at point: CGPoint, in viewport: CGSize) -> Coordinates {
        WebMercator.coordinates(unit(at: point, in: viewport))
    }

    /// The content follows the finger: a drag of `translation` points moves the centre the other way.
    public func panned(by translation: CGVector) -> MapCamera {
        let centre = WebMercator.unit(center)
        let moved = CGPoint(x: centre.x - translation.dx / worldSize, y: centre.y - translation.dy / worldSize)
        return MapCamera(center: WebMercator.coordinates(moved), zoom: zoom)
    }

    /// Zooms keeping the place under `anchor` still on screen.
    public func zoomed(to zoom: Double, about anchor: CGPoint, in viewport: CGSize) -> MapCamera {
        let target = MapCamera(center: center, zoom: zoom)
        let fixed = unit(at: anchor, in: viewport)
        let offset = CGPoint(x: anchor.x - viewport.width / 2, y: anchor.y - viewport.height / 2)
        let moved = CGPoint(x: fixed.x - offset.x / target.worldSize, y: fixed.y - offset.y / target.worldSize)
        return MapCamera(center: WebMercator.coordinates(moved), zoom: target.zoom)
    }

    /// The closest camera, up to `maxZoom`, that shows every coordinate with `padding` points to spare on each side.
    public static func fitting(_ coordinates: [Coordinates], in viewport: CGSize, padding: Double, maxZoom: Double) -> MapCamera? {
        guard let first = coordinates.first else { return nil }
        let units = coordinates.map(WebMercator.unit)
        let base = units[0].x
        let xs = units.map { base + WebMercator.wrappedDeltaX(from: base, to: $0.x) }, ys = units.map(\.y)
        let width = xs.max()! - xs.min()!, height = ys.max()! - ys.min()!
        let room = CGSize(width: max(viewport.width - padding * 2, 1), height: max(viewport.height - padding * 2, 1))
        let fit = [width > 0 ? Foundation.log2(Double(room.width) / (width * WebMercator.tileSize)) : maxZoom,
                   height > 0 ? Foundation.log2(Double(room.height) / (height * WebMercator.tileSize)) : maxZoom].min()!
        guard coordinates.count > 1 else { return MapCamera(center: first, zoom: maxZoom) }
        let centre = CGPoint(x: (xs.max()! + xs.min()!) / 2, y: (ys.max()! + ys.min()!) / 2)
        return MapCamera(center: WebMercator.coordinates(centre), zoom: min(fit, maxZoom))
    }

    /// How far apart two cameras are, in tiles at `level`.
    public func distanceInTiles(to other: MapCamera, level: Int) -> Double {
        let a = WebMercator.unit(center)
        let b = WebMercator.unit(other.center)
        let tiles = pow(2, Double(level))
        return hypot(WebMercator.wrappedDeltaX(from: a.x, to: b.x) * tiles, (b.y - a.y) * tiles)
    }

    private func unit(at point: CGPoint, in viewport: CGSize) -> CGPoint {
        let centre = WebMercator.unit(center)
        return CGPoint(x: centre.x + (point.x - viewport.width / 2) / worldSize, y: centre.y + (point.y - viewport.height / 2) / worldSize)
    }
}
