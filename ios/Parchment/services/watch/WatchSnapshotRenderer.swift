import CoreLocation
import Foundation
import MapLibre
import os
import ParchmentKit
import UIKit

/// Draws the watch's maps (31, *Map rendering*): the user's basemap in dark, as watchOS always is, with the route in
/// the accent, the destination or friend pinned and the position dot baked in. The watch draws nothing over it.
@MainActor
enum WatchSnapshotRenderer {
    /// A friend or the guidance view sits at this zoom; a route fits its whole line.
    static let closeZoom = 15.5
    static let maxBytes = 120 * 1024
    private static let log = Logger(subsystem: "app.parchment", category: "watch")

    static func draw(_ request: WatchSnapshotRequest, here: Coordinates?, avatar: UIImage? = nil) async -> URL? {
        guard let style = SnapshotStyle.file(dark: true, name: "watch") else {
            log.error("watch map not drawn: no basemap style")
            return nil
        }
        let size = CGSize(width: request.size.width, height: request.size.height)
        let options = MLNMapSnapshotOptions(styleURL: style.url, camera: MLNMapCamera(), size: size)
        options.scale = request.screen.scale
        let points = request.line + [request.pin, here].compactMap { $0 }
        switch request.kind {
        case .route where points.count > 1:
            options.coordinateBounds = bounds(points)
        default:
            guard let center = request.kind == .guidance ? (here ?? request.pin) : (request.pin ?? here) else { return nil }
            options.camera.centerCoordinate = CLLocationCoordinate2D(latitude: center.lat, longitude: center.lng)
            options.zoomLevel = closeZoom
        }
        guard let image = await SnapshotStyle.take(options, render: { overlay($0, request: request, here: here, avatar: avatar, attribution: style.attribution) })
        else {
            log.error("watch map not drawn: the snapshotter failed")
            return nil
        }
        return write(image, key: request.key)
    }

    /// The line's bounds with a margin, so the ends don't sit on the edge.
    static func bounds(_ points: [Coordinates]) -> MLNCoordinateBounds {
        let lats = points.map(\.lat), lngs = points.map(\.lng)
        let padLat = max(0.002, (lats.max()! - lats.min()!) * 0.15), padLng = max(0.002, (lngs.max()! - lngs.min()!) * 0.15)
        return MLNCoordinateBounds(sw: CLLocationCoordinate2D(latitude: lats.min()! - padLat, longitude: lngs.min()! - padLng),
                                   ne: CLLocationCoordinate2D(latitude: lats.max()! + padLat, longitude: lngs.max()! + padLng))
    }

    private static func overlay(_ snapshot: MLNMapSnapshot, request: WatchSnapshotRequest, here: Coordinates?, avatar: UIImage?,
                                attribution: String) -> UIImage {
        let base = snapshot.image
        let point = { (c: Coordinates) in snapshot.point(for: CLLocationCoordinate2D(latitude: c.lat, longitude: c.lng)) }
        let format = UIGraphicsImageRendererFormat()
        format.scale = base.scale
        return UIGraphicsImageRenderer(size: base.size, format: format).image { context in
            base.draw(at: .zero)
            let cg = context.cgContext
            if request.line.count > 1 {
                let path = UIBezierPath()
                path.move(to: point(request.line[0]))
                request.line.dropFirst().forEach { path.addLine(to: point($0)) }
                path.lineCapStyle = .round
                path.lineJoinStyle = .round
                UIColor.black.withAlphaComponent(0.5).setStroke()
                path.lineWidth = 7
                path.stroke()
                UIColor(named: "AccentColor")?.setStroke() ?? UIColor.systemBlue.setStroke()
                path.lineWidth = 5
                path.stroke()
            }
            if let pin = request.pin {
                if let avatar {
                    drawAvatar(avatar, at: point(pin), in: cg)
                } else if request.kind != .guidance {
                    dot(at: point(pin), radius: 7, fill: .systemRed)
                }
            }
            if let here { dot(at: point(here), radius: 6, fill: .systemBlue) }
            credit(attribution, size: base.size)
        }
    }

    private static func dot(at center: CGPoint, radius: CGFloat, fill: UIColor) {
        let ring = UIBezierPath(arcCenter: center, radius: radius + 2, startAngle: 0, endAngle: .pi * 2, clockwise: true)
        UIColor.white.setFill()
        ring.fill()
        fill.setFill()
        UIBezierPath(arcCenter: center, radius: radius, startAngle: 0, endAngle: .pi * 2, clockwise: true).fill()
    }

    private static func drawAvatar(_ avatar: UIImage, at center: CGPoint, in cg: CGContext) {
        let side: CGFloat = 30
        let rect = CGRect(x: center.x - side / 2, y: center.y - side / 2, width: side, height: side)
        UIColor.white.setFill()
        UIBezierPath(ovalIn: rect.insetBy(dx: -2, dy: -2)).fill()
        cg.saveGState()
        UIBezierPath(ovalIn: rect).addClip()
        avatar.draw(in: rect)
        cg.restoreGState()
    }

    /// The short credit line, bottom centre, inside the round corners of the watch's screen.
    private static func credit(_ text: String, size: CGSize) {
        guard !text.isEmpty else { return }
        let attributes: [NSAttributedString.Key: Any] = [.font: UIFont.systemFont(ofSize: 7), .foregroundColor: UIColor.white.withAlphaComponent(0.7)]
        let label = NSAttributedString(string: text, attributes: attributes)
        let bounds = label.boundingRect(with: CGSize(width: size.width * 0.7, height: 20), options: .usesLineFragmentOrigin, context: nil)
        label.draw(in: CGRect(x: (size.width - bounds.width) / 2, y: size.height - bounds.height - 6, width: bounds.width, height: bounds.height))
    }

    /// PNG when it fits the budget, else JPEG; the watch reads either.
    private static func write(_ image: UIImage, key: String) -> URL? {
        guard var data = image.pngData() else { return nil }
        if data.count > maxBytes, let jpeg = image.jpegData(compressionQuality: 0.75) { data = jpeg }
        let url = FileManager.default.temporaryDirectory.appending(path: "watch-\(UUID().uuidString).img")
        return (try? data.write(to: url)) != nil ? url : nil
    }
}
