import CoreGraphics
import Foundation

public nonisolated struct TileID: Hashable, Sendable, CustomStringConvertible {
    public var z: Int
    public var x: Int
    public var y: Int

    public init(z: Int, x: Int, y: Int) {
        self.z = z
        self.x = x
        self.y = y
    }

    public var parent: TileID? { z > 0 ? TileID(z: z - 1, x: x >> 1, y: y >> 1) : nil }

    public var children: [TileID] {
        [(0, 0), (1, 0), (0, 1), (1, 1)].map { TileID(z: z + 1, x: x * 2 + $0.0, y: y * 2 + $0.1) }
    }

    public var description: String { "\(z)/\(x)/\(y)" }
}

/// One image to draw: the whole of `tile`'s image fills `rect`, clipped to `clip`.
public nonisolated struct TileDraw: Equatable, Sendable {
    public var tile: TileID
    public var rect: CGRect
    public var clip: CGRect
}

/// A tile in view at one level, with where it sits on screen. `id` is wrapped east–west; `rect` isn't.
public nonisolated struct TileSlot: Equatable, Sendable {
    public var id: TileID
    public var rect: CGRect
}

/// Which raster tiles a camera needs, what stands in for missing ones, and the order to fetch them (31i *Tile loading*).
public nonisolated struct TilePyramid: Sendable {
    public var minZoom: Int
    public var maxZoom: Int
    /// Levels up an ancestor may be scaled from.
    public var ancestorDepth = 4

    public init(minZoom: Int = 0, maxZoom: Int = 18) {
        self.minZoom = minZoom
        self.maxZoom = maxZoom
    }

    /// `round(zoom)`, so a tile is drawn between 0.71× and 1.41× its size.
    public func level(for zoom: Double) -> Int {
        min(max(Int(zoom.rounded()), minZoom), maxZoom)
    }

    /// The tiles at `level` covering the viewport, nearest the centre first. `margin` widens it by whole tiles.
    public func cover(_ camera: MapCamera, viewport: CGSize, level: Int, margin: Int = 0) -> [TileSlot] {
        let count = 1 << level
        let size = WebMercator.tileSize * pow(2, camera.zoom - Double(level))
        let centre = WebMercator.unit(camera.center)
        let cx = centre.x * Double(count), cy = centre.y * Double(count)
        let halfW = viewport.width / 2 / size, halfH = viewport.height / 2 / size
        let x0 = Int(floor(cx - halfW)) - margin, x1 = Int(ceil(cx + halfW)) - 1 + margin
        let y0 = max(Int(floor(cy - halfH)) - margin, 0), y1 = min(Int(ceil(cy + halfH)) - 1 + margin, count - 1)
        guard x0 <= x1, y0 <= y1 else { return [] }
        var slots: [(TileSlot, Double)] = []
        for y in y0...y1 {
            for x in x0...x1 {
                let rect = CGRect(x: viewport.width / 2 + (Double(x) - cx) * size, y: viewport.height / 2 + (Double(y) - cy) * size,
                                  width: size, height: size)
                let wrapped = ((x % count) + count) % count
                let distance = hypot(Double(x) + 0.5 - cx, Double(y) + 0.5 - cy)
                slots.append((TileSlot(id: TileID(z: level, x: wrapped, y: y), rect: rect), distance))
            }
        }
        return slots.sorted { $0.1 < $1.1 }.map(\.0)
    }

    /// What to draw for each slot: the tile; else its nearest available ancestor scaled up, with any available children
    /// one level down over it; else nothing, leaving the background. Never a hole while an ancestor or child is in memory.
    public func draws(for slots: [TileSlot], isAvailable: (TileID) -> Bool) -> [TileDraw] {
        var draws: [TileDraw] = []
        for slot in slots {
            if isAvailable(slot.id) {
                draws.append(TileDraw(tile: slot.id, rect: slot.rect, clip: slot.rect))
                continue
            }
            if let ancestor = ancestor(of: slot.id, isAvailable: isAvailable) {
                draws.append(TileDraw(tile: ancestor, rect: Self.rect(of: ancestor, from: slot), clip: slot.rect))
            }
            guard slot.id.z < maxZoom else { continue }
            let half = slot.rect.width / 2
            for child in slot.id.children where isAvailable(child) {
                let rect = CGRect(x: slot.rect.minX + Double(child.x & 1) * half, y: slot.rect.minY + Double(child.y & 1) * half,
                                  width: half, height: half)
                draws.append(TileDraw(tile: child, rect: rect, clip: rect))
            }
        }
        return draws
    }

    /// Tiles to request, highest priority first: the visible level, the level above it so zooming out is instant, then
    /// (once the map is still) a ring one tile beyond the viewport.
    public func fetchOrder(_ camera: MapCamera, viewport: CGSize, still: Bool) -> [TileID] {
        let level = level(for: camera.zoom)
        var seen = Set<TileID>()
        var order: [TileID] = []
        func add(_ slots: [TileSlot]) {
            for slot in slots where seen.insert(slot.id).inserted { order.append(slot.id) }
        }
        add(cover(camera, viewport: viewport, level: level))
        if level > minZoom { add(cover(camera, viewport: viewport, level: level - 1)) }
        if still { add(cover(camera, viewport: viewport, level: level, margin: 1)) }
        return order
    }

    /// Everything a request may keep running for: the visible level with its ring, and the level above.
    public func retained(_ camera: MapCamera, viewport: CGSize) -> Set<TileID> {
        let level = level(for: camera.zoom)
        var keep = Set(cover(camera, viewport: viewport, level: level, margin: 1).map(\.id))
        if level > minZoom { keep.formUnion(cover(camera, viewport: viewport, level: level - 1).map(\.id)) }
        return keep
    }

    private func ancestor(of tile: TileID, isAvailable: (TileID) -> Bool) -> TileID? {
        var current = tile
        for _ in 0..<ancestorDepth {
            guard let parent = current.parent, parent.z >= minZoom else { return nil }
            if isAvailable(parent) { return parent }
            current = parent
        }
        return nil
    }

    /// Where the whole of `ancestor`'s image goes so that the part over `slot` lines up with it.
    static func rect(of ancestor: TileID, from slot: TileSlot) -> CGRect {
        let levels = slot.id.z - ancestor.z
        let span = 1 << levels
        let size = slot.rect.width * Double(span)
        let offsetX = Double(slot.id.x - ancestor.x * span), offsetY = Double(slot.id.y - ancestor.y * span)
        return CGRect(x: slot.rect.minX - offsetX * slot.rect.width, y: slot.rect.minY - offsetY * slot.rect.width, width: size, height: size)
    }
}
