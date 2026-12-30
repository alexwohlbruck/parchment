import CoreGraphics
import Foundation
import Observation
import ParchmentKit

/// What the canvas editor asks of the map, so it never reaches into the engine.
@MainActor
protocol CanvasMap: AnyObject {
    func fly(to camera: CanvasCamera)
    /// Frames `[minLng, minLat, maxLng, maxLat]`; a single point at zoom `max(15, current)`.
    func fit(_ bounds: [Double])
    var camera: CanvasCamera? { get }
    func screenPoint(_ coordinates: Coordinates) -> CGPoint?
}

/// What a tap on the map hit while a canvas is open (`useCanvasPicking`).
enum CanvasTap: Equatable {
    case mark(String)
    case feature(properties: [String: JSONValue], at: Coordinates, layerKind: CanvasLayer.Kind?)
    case nothing
}

/// The canvases the map draws: the switched-on ones and the editor's working copy, which claims its canvas.
@Observable
final class CanvasMapStore {
    static let shared = CanvasMapStore()

    /// The editor's working copy, drawn under its own key in place of the saved version.
    var editor: CanvasRenderPlan.Canvas?
    @ObservationIgnored weak var map: CanvasMap?
    /// A canvas opened by its public link, drawn under its own key.
    var publicCanvas: CanvasRenderPlan.Canvas?
    /// Set while a public canvas is open: a tap on one of its marks or features; nil leaves the tap to the map.
    @ObservationIgnored var onPublicTap: ((CanvasTap) -> Void)?
    /// The tool bar's height over the map while it shows, which Add point and the attribution rise above.
    var toolbarHeight: CGFloat = 0 {
        didSet { if toolbarHeight != oldValue { MapStore.shared.engine?.updateAttribution() } }
    }
    /// The open editor, whose tools and handles the map's drawing layer serves.
    var editing: CanvasEditorStore?
    /// Set while the editor is open: a tap belongs to the canvas, never a POI.
    @ObservationIgnored var onTap: ((CanvasTap) -> Void)?

    static let groupId = "virtual:canvases"

    /// The main map's canvases: switched on, the master switch on, minus the one being edited, in activation order.
    func mainCanvases(store: CanvasesStore = .shared, layers: LayersStore = .shared) -> [CanvasRenderPlan.Canvas] {
        guard layers.groupOverrides[Self.groupId] ?? true else { return [] }
        return store.activeCanvases.filter { $0.id != editor?.id && CanvasesStore.hasBody($0) }
            .map { CanvasRenderPlan.Canvas(id: $0.id, body: CanvasBody($0.body)) }
    }
}
