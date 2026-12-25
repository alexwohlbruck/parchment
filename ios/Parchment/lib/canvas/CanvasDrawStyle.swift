import Foundation
import ParchmentKit

/// The style fields a new mark takes from its tool, keyed as the mark stores them; only what was set.
typealias DrawStyle = [String: JSONValue]

/// `canvas-draw-style.ts`: which style rows each tool has, their ranges, and what a new mark inherits.
nonisolated enum CanvasDrawStyle {
    enum Option: String, CaseIterable, Sendable {
        case color, strokeWidth, strokeStyle, strokeOpacity, strokeCap, fillColor, fillOpacity, icon, markerShape, markerSize
        case labelSize, textBackground
    }

    private static let stroke: [Option] = [.color, .strokeWidth, .strokeStyle, .strokeOpacity]
    private static let outline = stroke + [.strokeCap]
    private static let area = stroke + [.fillColor, .fillOpacity]

    /// `TOOL_STYLE_OPTIONS`, in the order the rows are offered.
    static func options(_ tool: CanvasTool) -> [Option] {
        switch tool {
        case .pin: [.color, .icon, .markerShape, .markerSize]
        case .erase: []
        case .line, .route, .doodle: outline
        case .polygon, .rectangle, .circle, .isochrone: area
        case .text: [.color, .labelSize, .textBackground]
        case .note: [.color, .labelSize]
        }
    }

    static func has(_ tool: CanvasTool, _ option: Option) -> Bool { options(tool).contains(option) }

    /// `STYLE_RANGES`; opacities are percentages.
    static func range(_ option: Option) -> (min: Double, max: Double, step: Double)? {
        switch option {
        case .strokeWidth: (1, 24, 1)
        case .strokeOpacity, .fillOpacity: (0, 100, 5)
        case .markerSize: (4, 20, 0.5)
        case .labelSize: (8, 32, 1)
        default: nil
        }
    }

    static func percentLabel(_ value: Double) -> String { "\(Int((value * 100).rounded()))%" }

    /// `drawStylePatch`: the part of a style this tool can draw, and only what was set.
    static func patch(_ tool: AnnotationTool, _ style: DrawStyle) -> DrawStyle {
        var patch: DrawStyle = [:]
        for option in options(CanvasTool(tool)) {
            if let value = style[option.rawValue], value != .null { patch[option.rawValue] = value }
        }
        return patch
    }

    /// `adoptStyle`: a selected mark's style becomes its tool's, replacing rather than merging.
    static func adopt(_ styles: [AnnotationTool: DrawStyle], _ annotation: CanvasAnnotation) -> [AnnotationTool: DrawStyle] {
        var styles = styles
        styles[annotation.tool] = patch(annotation.tool, annotation.json)
        return styles
    }
}
