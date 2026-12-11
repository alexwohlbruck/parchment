@preconcurrency import MapLibre
import UIKit

/// The chevrons and two-headed arrows along a route line, on their own source above the line layers.
@MainActor
enum RouteArrowLayers {
    static func add(_ pieces: [RouteArrows.Piece], prefix: String, to style: MLNStyle, below anchor: MLNStyleLayer?) {
        remove(prefix: prefix, from: style)
        guard !pieces.isEmpty else { return }
        if style.image(forName: RouteArrows.chevronImage) == nil {
            style.setImage(image(RouteArrows.chevronPaths), forName: RouteArrows.chevronImage)
        }
        if style.image(forName: RouteArrows.bidirectionalImage) == nil {
            style.setImage(image(RouteArrows.bidirectionalPaths), forName: RouteArrows.bidirectionalImage)
        }
        let features = pieces.compactMap { piece -> MLNPolylineFeature? in
            var coordinates = piece.coordinates.filter { $0.count >= 2 }.map { CLLocationCoordinate2D(latitude: $0[1], longitude: $0[0]) }
            guard coordinates.count >= 2 else { return nil }
            let feature = MLNPolylineFeature(coordinates: &coordinates, count: UInt(coordinates.count))
            feature.attributes = ["bidir": piece.bidirectional]
            return feature
        }
        let source = MLNShapeSource(identifier: "\(prefix)-symbols", shape: MLNShapeCollectionFeature(shapes: features))
        style.addSource(source)
        for (suffix, image, bidirectional) in [("oneway", RouteArrows.chevronImage, false), ("bidir", RouteArrows.bidirectionalImage, true)] {
            let layer = MLNSymbolStyleLayer(identifier: "\(prefix)-line-\(suffix)", source: source)
            layer.predicate = NSPredicate(format: bidirectional ? "bidir == YES" : "bidir != YES")
            layer.symbolPlacement = NSExpression(forConstantValue: "line")
            layer.symbolSpacing = NSExpression(forConstantValue: RouteArrows.spacing)
            layer.iconImageName = NSExpression(forConstantValue: image)
            layer.iconRotationAlignment = NSExpression(forConstantValue: "map")
            layer.keepsIconUpright = NSExpression(forConstantValue: false)
            layer.iconAllowsOverlap = NSExpression(forConstantValue: true)
            layer.iconIgnoresPlacement = NSExpression(forConstantValue: true)
            if let anchor { style.insertLayer(layer, below: anchor) } else { style.addLayer(layer) }
        }
    }

    static func remove(prefix: String, from style: MLNStyle) {
        for suffix in ["oneway", "bidir"] {
            if let layer = style.layer(withIdentifier: "\(prefix)-line-\(suffix)") { style.removeLayer(layer) }
        }
        if let source = style.source(withIdentifier: "\(prefix)-symbols") { style.removeSource(source) }
    }

    /// A Lucide glyph in white with a soft dark halo, 22 pt (`ensureLucideImage`).
    private static func image(_ paths: [[CGPoint]]) -> UIImage {
        let size: CGFloat = 22
        return UIGraphicsImageRenderer(size: CGSize(width: size, height: size)).image { context in
            let cg = context.cgContext
            cg.scaleBy(x: size / 24, y: size / 24)
            cg.setLineCap(.round)
            cg.setLineJoin(.round)
            for (color, width) in [(UIColor.black.withAlphaComponent(0.3), 4.0), (UIColor.white, 2.5)] {
                cg.setStrokeColor(color.cgColor)
                cg.setLineWidth(width)
                for path in paths {
                    cg.addLines(between: path)
                    cg.strokePath()
                }
            }
        }
    }
}
