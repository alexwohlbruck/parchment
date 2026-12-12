import ParchmentKit
import SwiftUI

/// A place drawn on the watch map (31i, E7): its symbol in its colour on a disc.
struct MapPin: Hashable, Identifiable {
    var id: String
    var name: String
    var coordinates: Coordinates
    var symbol: String
    var color: String
    /// A friend's picture in `ImageStore`, drawn in place of the symbol once it's here.
    var avatar: String?
    /// The place's app path, so its page can look it up.
    var path: String?

    static let size = 28.0
    static let selectedSize = 36.0
    static let hitTarget = 44.0

    static func place(_ name: String, at coordinates: Coordinates, path: String? = nil, symbol: String = "mappin",
                      color: String = "#FF3B30") -> MapPin {
        MapPin(id: "\(coordinates.lat),\(coordinates.lng)", name: name, coordinates: coordinates, symbol: symbol, color: color, path: path)
    }

    var isFriend: Bool { avatar != nil || id.hasPrefix("friend-") }

    /// A location marked on the watch (31n), whose page is its own.
    var markedId: String? { id.hasPrefix("marked-") ? String(id.dropFirst("marked-".count)) : nil }

    static func marked(_ location: MarkedLocation) -> MapPin {
        MapPin(id: "marked-\(location.id)", name: t("watch.map.marked"), coordinates: location.coordinates, symbol: "flag.fill", color: "#F43F5E")
    }

    var place: WatchPlaceRef { WatchPlaceRef(id: id, name: name, coordinates: coordinates, path: path) }

    static func friend(_ friend: WatchContext.Friend) -> MapPin {
        MapPin(id: "friend-\(friend.handle)", name: friend.name, coordinates: friend.coordinates, symbol: "person.fill", color: "#FF9500",
               avatar: friend.avatar)
    }
}

/// What a map shows on top of the tiles.
struct MapOverlays: Hashable {
    var pins: [MapPin] = []
    var route: [Coordinates] = []
    /// Backtrack's recorded path (31n), dashed.
    var trail: [Coordinates] = []
}

/// Draws the tiles and overlays into the map's `Canvas`. Screen-space overlays stay crisp at any zoom.
enum MapCanvasRenderer {
    static let dotRadius = 6.0
    static let ringWidth = 2.0
    static let haloAccuracy = 20.0
    static let coneDegrees = 60.0
    static let coneLength = 34.0
    static let routeWidth = 5.0
    static let casingWidth = 1.5
    static let trailWidth = 3.0
    static let trailDash = 6.0
    /// Where nothing saved can draw with no connection (31l).
    static let offlineFill = Color(white: 0.22)

    struct Frame {
        var camera: MapCamera
        var size: CGSize
        var date: Date
        var dimmed: Bool
        var fix: MapLocationService.Fix?
        var heading: Double?
        var selected: String?
        var accent: Color
    }

    static func draw(_ context: GraphicsContext, frame: Frame, tiles: MapTileStore, overlays: MapOverlays) {
        let bounds = CGRect(origin: .zero, size: frame.size)
        context.fill(Path(bounds), with: .color(tiles.isOffline ? offlineFill : tiles.background))
        drawTiles(context, frame: frame, tiles: tiles)
        drawRoute(context, frame: frame, route: overlays.route, casing: tiles.background)
        drawTrail(context, frame: frame, trail: overlays.trail)
        for pin in overlays.pins { drawPin(context, frame: frame, pin: pin) }
        if let fix = frame.fix { drawDot(context, frame: frame, fix: fix) }
    }

    private static func drawTiles(_ context: GraphicsContext, frame: Frame, tiles: MapTileStore) {
        let pyramid = tiles.pyramid
        let slots = pyramid.cover(frame.camera, viewport: frame.size, level: pyramid.level(for: frame.camera.zoom))
        let pixel = 1 / WatchDevice.screenScale
        for draw in pyramid.draws(for: slots, isAvailable: tiles.isAvailable) {
            guard let image = tiles.image(draw.tile) else { continue }
            var layer = context
            layer.opacity = tiles.opacity(draw.tile, at: frame.date) * (frame.dimmed ? 0.5 : 1)
            layer.clip(to: Path(snap(draw.clip, to: pixel)))
            layer.draw(Image(decorative: image, scale: Double(tiles.scale)), in: draw.rect.insetBy(dx: -pixel / 2, dy: -pixel / 2))
        }
    }

    private static func drawRoute(_ context: GraphicsContext, frame: Frame, route: [Coordinates], casing: Color) {
        guard route.count > 1 else { return }
        var path = Path()
        path.addLines(route.map { frame.camera.point(for: $0, in: frame.size) })
        let style = StrokeStyle(lineWidth: routeWidth, lineCap: .round, lineJoin: .round)
        if frame.dimmed {
            context.stroke(path, with: .color(frame.accent), style: StrokeStyle(lineWidth: 1, lineCap: .round, lineJoin: .round))
            return
        }
        context.stroke(path, with: .color(casing), style: StrokeStyle(lineWidth: routeWidth + casingWidth * 2, lineCap: .round, lineJoin: .round))
        context.stroke(path, with: .color(frame.accent), style: style)
    }

    private static func drawTrail(_ context: GraphicsContext, frame: Frame, trail: [Coordinates]) {
        guard trail.count > 1 else { return }
        var path = Path()
        path.addLines(trail.map { frame.camera.point(for: $0, in: frame.size) })
        context.stroke(path, with: .color(frame.accent), style: StrokeStyle(lineWidth: frame.dimmed ? 1 : trailWidth, lineCap: .round, lineJoin: .round,
                                                                              dash: [trailDash, trailDash]))
    }

    private static func drawPin(_ context: GraphicsContext, frame: Frame, pin: MapPin) {
        let centre = frame.camera.point(for: pin.coordinates, in: frame.size)
        let size = pin.id == frame.selected ? MapPin.selectedSize : MapPin.size
        guard CGRect(origin: .zero, size: frame.size).insetBy(dx: -size, dy: -size).contains(centre) else { return }
        let disc = Path(ellipseIn: CGRect(x: centre.x - size / 2, y: centre.y - size / 2, width: size, height: size))
        let color = Color(css: pin.color)
        if frame.dimmed {
            context.stroke(disc, with: .color(color), lineWidth: 1.5)
            return
        }
        context.fill(disc, with: .color(color))
        if let key = pin.avatar, let avatar = ImageStore.shared.image(key) {
            var clipped = context
            clipped.clip(to: disc)
            clipped.draw(Image(uiImage: avatar), in: disc.boundingRect)
            context.stroke(disc, with: .color(.white), lineWidth: 1.5)
            return
        }
        context.stroke(disc, with: .color(.white), lineWidth: 1.5)
        var symbol = context.resolve(Image(systemName: pin.symbol))
        symbol.shading = .color(.white)
        let glyph = size * 0.5
        context.draw(symbol, in: CGRect(x: centre.x - glyph / 2, y: centre.y - glyph / 2, width: glyph, height: glyph))
    }

    private static func drawDot(_ context: GraphicsContext, frame: Frame, fix: MapLocationService.Fix) {
        let centre = frame.camera.point(for: fix.coordinates, in: frame.size)
        let blue = Color.blue
        if fix.accuracy > haloAccuracy, !frame.dimmed {
            let radius = fix.accuracy / WebMercator.metresPerPoint(lat: fix.coordinates.lat, zoom: frame.camera.zoom)
            if radius > dotRadius + ringWidth {
                context.fill(Path(ellipseIn: CGRect(x: centre.x - radius, y: centre.y - radius, width: radius * 2, height: radius * 2)),
                             with: .color(blue.opacity(0.15)))
            }
        }
        if let heading = frame.heading, !frame.dimmed {
            var cone = Path()
            cone.move(to: centre)
            cone.addArc(center: centre, radius: coneLength, startAngle: .degrees(heading - 90 - coneDegrees / 2),
                        endAngle: .degrees(heading - 90 + coneDegrees / 2), clockwise: false)
            cone.closeSubpath()
            context.fill(cone, with: .radialGradient(Gradient(colors: [blue.opacity(0.6), blue.opacity(0)]), center: centre,
                                                       startRadius: dotRadius, endRadius: coneLength))
        }
        let outer = dotRadius + ringWidth
        let ring = Path(ellipseIn: CGRect(x: centre.x - outer, y: centre.y - outer, width: outer * 2, height: outer * 2))
        let dot = Path(ellipseIn: CGRect(x: centre.x - dotRadius, y: centre.y - dotRadius, width: dotRadius * 2, height: dotRadius * 2))
        if frame.dimmed {
            context.stroke(dot, with: .color(blue), lineWidth: 1.5)
        } else {
            context.fill(ring, with: .color(.white))
            context.fill(dot, with: .color(blue))
        }
    }

    /// Tile edges on whole pixels, so neighbours meet with no hairline between them.
    private static func snap(_ rect: CGRect, to pixel: Double) -> CGRect {
        let minX = (rect.minX / pixel).rounded() * pixel, minY = (rect.minY / pixel).rounded() * pixel
        let maxX = (rect.maxX / pixel).rounded() * pixel, maxY = (rect.maxY / pixel).rounded() * pixel
        return CGRect(x: minX, y: minY, width: maxX - minX, height: maxY - minY)
    }

    /// The pin under a tap, nearest first, within the 44 pt target.
    static func pin(at point: CGPoint, camera: MapCamera, size: CGSize, pins: [MapPin]) -> MapPin? {
        pins.map { ($0, hypot(camera.point(for: $0.coordinates, in: size).x - point.x, camera.point(for: $0.coordinates, in: size).y - point.y)) }
            .filter { $0.1 <= MapPin.hitTarget / 2 }
            .min { $0.1 < $1.1 }?.0
    }
}
