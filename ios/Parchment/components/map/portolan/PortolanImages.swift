import ParchmentKit
import UIKit

/// The web's `lib/transit/portolan/images.ts`: marker dots, bundle pills, bullets and bullet strips, drawn at 2x and
/// named for their content, so a cached image is never wrong.
final class PortolanImages {
    private static let scale: CGFloat = 2
    private static let dotD: CGFloat = 7
    private static let bulletH: CGFloat = 14
    private static let dimAlpha: CGFloat = 0.4
    private static let font = UIFont.systemFont(ofSize: 9.5, weight: .semibold)

    private var bullets: [String: UIImage?] = [:]

    /// The image for one of the network's ids, or nil for an id that isn't one.
    func draw(_ id: String) -> UIImage? {
        if let spec = id.suffix(after: "dots-") { return Self.dots(spec) }
        if let span = id.suffix(after: "pill-") { return Double(span).map { Self.pill(CGFloat($0)) } }
        if let ids = id.suffix(after: "row-") { return row(ids.components(separatedBy: "|")) }
        if id.hasPrefix("blt-") { return bullet(id) }
        return nil
    }

    private static func render(_ w: CGFloat, _ h: CGFloat, _ draw: (CGContext) -> Void) -> UIImage {
        let format = UIGraphicsImageRendererFormat()
        format.scale = scale
        format.opaque = false
        let size = CGSize(width: max(1, (w * scale).rounded(.up)) / scale, height: max(1, (h * scale).rounded(.up)) / scale)
        return UIGraphicsImageRenderer(size: size, format: format).image { draw($0.cgContext) }
    }

    private static func color(_ hex: String) -> UIColor {
        UIColor(hex: UInt32(hex, radix: 16) ?? 0x888888)
    }

    /// One dot per stopping line at its ribbon's slot, the offset baked in so `icon-rotate` carries it.
    private static func dots(_ spec: String) -> UIImage {
        let dots = spec.components(separatedBy: ";").map { part -> (hex: String, off: CGFloat) in
            let fields = part.components(separatedBy: "@")
            let hex = fields[0].wholeMatch(of: /[0-9a-fA-F]{6}/) != nil ? fields[0] : "888888"
            return (hex, fields.count > 1 ? Double(fields[1]).map { CGFloat($0) } ?? 0 : 0)
        }
        let reach = dots.map { abs($0.off) }.max() ?? 0
        let w = dotD + 2 * reach
        return render(w, dotD) { context in
            for dot in dots {
                context.setFillColor(color(dot.hex).cgColor)
                context.fillEllipse(in: CGRect(x: w / 2 + dot.off - dotD / 2, y: 0, width: dotD, height: dotD))
            }
        }
    }

    /// Lines filling the whole bundle: a white pill lying across it.
    private static func pill(_ span: CGFloat) -> UIImage {
        let w = span + dotD + 2
        return render(w, dotD + 2) { _ in
            let path = UIBezierPath(roundedRect: CGRect(x: 1, y: 1.5, width: w - 2, height: dotD), cornerRadius: dotD / 2)
            UIColor.white.setFill()
            path.fill()
            UIColor(red: 10 / 255, green: 10 / 255, blue: 16 / 255, alpha: 0.55).setStroke()
            path.lineWidth = 1
            path.stroke()
        }
    }

    /// A bullet: a 1:1 outline for one or two glyphs, a pill for a word; `~` fades it whole.
    private func bullet(_ id: String) -> UIImage? {
        if let cached = bullets[id] { return cached }
        let image = Self.drawBullet(id)
        bullets[id] = image
        return image
    }

    private static func drawBullet(_ id: String) -> UIImage? {
        let dim = id.hasSuffix(StationSymbols.dimSuffix)
        let bare = dim ? String(id.dropLast(StationSymbols.dimSuffix.count)) : id
        guard let match = bare.wholeMatch(of: /blt-([0-9a-fA-F]{6})-([a-z]*)-(.+)/) else { return nil }
        let hex = String(match.1), label = String(match.3)
        let shape = TransitBullets.Shape(curated: match.2.isEmpty ? nil : String(match.2))
        let compact = TransitBullets.isCompact(label)
        let geometry = TransitBullets.geometry(shape, compact: compact, height: bulletH)
        let ink: [NSAttributedString.Key: Any] = [
            .font: font,
            .foregroundColor: CSSColor(TransitBullets.textColor(hex)).map(UIColor.init(css:)) ?? .white,
        ]
        let textSize = (label as NSString).size(withAttributes: ink)
        let w = compact ? geometry.minWidth : ((textSize.width.rounded(.up) + 9) * shape.pad).rounded(.up)
        let h = geometry.height
        return render(w, h) { context in
            context.setAlpha(dim ? dimAlpha : 1)
            context.beginTransparencyLayer(auxiliaryInfo: nil)
            color(hex).setFill()
            outline(geometry, shape: shape, in: CGRect(x: 0, y: 0, width: w, height: h)).fill()
            let mid = h / 2 + (geometry.textShift > 0 ? geometry.textShift : 0.5)
            let origin = CGPoint(x: (w - textSize.width) / 2, y: mid - (font.ascender - font.descender) / 2)
            (label as NSString).draw(at: origin, withAttributes: ink)
            context.endTransparencyLayer()
        }
    }

    private static func outline(_ geometry: TransitBullets.Geometry, shape: TransitBullets.Shape, in rect: CGRect) -> UIBezierPath {
        if let polygon = shape.polygon {
            let path = UIBezierPath()
            for (i, p) in polygon.enumerated() {
                let point = CGPoint(x: rect.minX + p.x * rect.width, y: rect.minY + p.y * rect.height)
                if i == 0 { path.move(to: point) } else { path.addLine(to: point) }
            }
            path.close()
            return path
        }
        switch geometry.corners {
        case .capsule: return UIBezierPath(ovalIn: rect)
        case .all(let radius): return UIBezierPath(roundedRect: rect, cornerRadius: radius)
        case .topTrailing(let radius):
            return UIBezierPath(roundedRect: rect, byRoundingCorners: .topRight, cornerRadii: CGSize(width: radius, height: radius))
        }
    }

    /// A whole strip in one image, wrapped past 8 into balanced, centred rows: never truncated.
    private func row(_ ids: [String]) -> UIImage? {
        let parts = ids.compactMap { bullet($0) }
        guard !parts.isEmpty else { return nil }
        let gap: CGFloat = 3, vgap: CGFloat = 2
        let per = Int((Double(parts.count) / (Double(parts.count) / 8).rounded(.up)).rounded(.up))
        let rows = stride(from: 0, to: parts.count, by: per).map { Array(parts[$0..<min($0 + per, parts.count)]) }
        let rowWidth = { (row: [UIImage]) in row.reduce(0) { $0 + $1.size.width } + gap * CGFloat(row.count - 1) }
        let w = rows.map(rowWidth).max() ?? 0
        let rowH = parts.map(\.size.height).max() ?? 0
        return Self.render(w, rowH * CGFloat(rows.count) + vgap * CGFloat(rows.count - 1)) { _ in
            var y: CGFloat = 0
            for row in rows {
                var x = ((w - rowWidth(row)) / 2 * Self.scale).rounded() / Self.scale
                for part in row {
                    part.draw(at: CGPoint(x: x, y: y))
                    x += part.size.width + gap
                }
                y += rowH + vgap
            }
        }
    }
}

private extension String {
    func suffix(after prefix: String) -> String? {
        hasPrefix(prefix) ? String(dropFirst(prefix.count)) : nil
    }
}
