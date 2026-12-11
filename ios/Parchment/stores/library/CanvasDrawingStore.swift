import Foundation
import Observation
import ParchmentKit

/// `useCanvasAnnotations`: the armed tool, the shape half drawn with it, each tool's style for the next mark, and
/// the engine calls behind Route and Travel time. Committed marks, erasures and every change go to the editor.
@Observable
final class CanvasDrawingStore {
    /// The tool bar's buttons; three of them hold a group of tools and remember the last one used.
    enum Slot: String, CaseIterable, Hashable {
        case select, pin, line, shape, doodle, text, erase

        var tools: [CanvasTool] {
            switch self {
            case .select: []
            case .pin: [.pin]
            case .line: [.line, .route]
            case .shape: [.polygon, .rectangle, .circle, .isochrone]
            case .doodle: [.doodle]
            case .text: [.text, .note]
            case .erase: [.erase]
            }
        }

        static func of(_ tool: CanvasTool) -> Slot { allCases.first { $0.tools.contains(tool) } ?? .select }
    }

    /// The half-drawn state, for the editor's undo history.
    nonisolated struct Snapshot: Equatable {
        var tool: CanvasTool?
        var positions: [[Double]]
        var routed: JSONValue?
        var isochrone: JSONValue?
    }

    /// Words being typed on the map: a new text mark or note at a point, or an existing one's.
    nonisolated struct Typing: Equatable {
        var tool: AnnotationTool
        var position: [Double]
        var annotationId: String?
        var text: String
    }

    private(set) var tool: CanvasTool?
    private(set) var positions: [[Double]] = []
    private(set) var routed: JSONValue?
    private(set) var isochrone: JSONValue?
    private(set) var slotTools: [Slot: CanvasTool] = [.line: .line, .shape: .polygon, .text: .text]
    private(set) var styles: [AnnotationTool: DrawStyle] = [:]
    private(set) var routeMode = "walking"
    private(set) var isochroneMode = IsochroneMode.walk
    private(set) var isochroneMinutes = 15
    private(set) var pending = false
    var typing: Typing?
    /// How a new point goes down: under the crosshair with Add point for touch, where the pointer taps otherwise.
    var placementMode: PlacementMode = .crosshair
    /// Add point here closes the polygon, as a tap on its first point does.
    private(set) var crosshairCloses = false
    /// The map point under the crosshair, `[lng, lat]`.
    @ObservationIgnored private(set) var crosshair: [Double]?

    @ObservationIgnored var onCommit: ((CanvasAnnotation) -> Void)?
    @ObservationIgnored var onErase: ((String) -> Void)?
    @ObservationIgnored var onChange: (() -> Void)?
    @ObservationIgnored private var snapping: Task<Void, Never>?
    @ObservationIgnored private var reaching: Task<Void, Never>?
    @ObservationIgnored private let snapper: RouteSnappingService
    @ObservationIgnored private let isochrones: IsochroneService
    @ObservationIgnored private let banners: BannerStore

    init(snapper: RouteSnappingService = .shared, isochrones: IsochroneService = .shared, banners: BannerStore = .shared) {
        self.snapper = snapper
        self.isochrones = isochrones
        self.banners = banners
    }

    var drawing: AnnotationTool? { tool?.drawing }
    var isArmed: Bool { tool != nil }
    var canFinish: Bool { drawing.map { AnnotationTools.isComplete($0, positions.count) } ?? false }
    /// A shape is under way: Done takes Redo's place.
    var inProgress: Bool { drawing.map { !AnnotationTools.autocompletes($0) && $0 != .doodle } == true && !positions.isEmpty }
    var canRoute: Bool { IntegrationsStore.shared.isRoutingActive }

    /// The armed tool's style for the next mark.
    func style(_ tool: AnnotationTool) -> DrawStyle { styles[tool] ?? [:] }

    var color: String { drawing.flatMap { style($0)["color"]?.stringValue } ?? (drawing == .note ? AnnotationStyle.defaultNoteColor : AnnotationStyle.defaultColor) }

    /// The tool's one-line hint while nothing is placed; Select, Pin and Erase have none.
    var hintKey: String? {
        guard let tool, positions.isEmpty, typing == nil, ![.pin, .erase].contains(tool) else { return nil }
        return "canvases.toolbar.tapHints.\(tool.rawValue)"
    }

    /// The shape being drawn, in the tool's style, once it has a point.
    var draft: CanvasAnnotation? {
        guard let drawing, !positions.isEmpty else { return nil }
        var json: [String: JSONValue] = [
            "id": "annotation-draft", "tool": .string(drawing.rawValue),
            "positions": .array(positions.map { .array($0.map(JSONValue.number)) }), "color": .string(color),
        ]
        for (key, value) in CanvasDrawStyle.patch(drawing, style(drawing)) { json[key] = value }
        if drawing == .route, let routed { json["routed"] = routed }
        return CanvasAnnotation(json)
    }

    // MARK: Arming

    /// Arms a tool; the armed one again disarms. Route and Travel time need a routing engine.
    func arm(_ next: CanvasTool?) {
        guard let next, next != tool else { return disarm() }
        if [.route, .isochrone].contains(next), !canRoute { return }
        cancelRequests()
        positions = []
        routed = nil
        isochrone = nil
        typing = nil
        tool = next
        let slot = Slot.of(next)
        if slot.tools.count > 1 { slotTools[slot] = next }
        onChange?()
    }

    func disarm() {
        guard tool != nil || !positions.isEmpty else { return }
        cancelRequests()
        tool = nil
        positions = []
        routed = nil
        isochrone = nil
        onChange?()
    }

    func tool(in slot: Slot) -> CanvasTool? { slotTools[slot] ?? slot.tools.first }

    // MARK: Placing

    /// The armed tool places points, so touch aims it with the crosshair; Doodle draws and Erase takes marks away.
    var placesByCrosshair: Bool { placementMode == .crosshair && drawing != nil && drawing != .doodle && typing == nil }

    func aim(_ position: [Double]?, closes: Bool) {
        crosshair = position
        if crosshairCloses != closes { crosshairCloses = closes }
    }

    var crosshairAction: AnnotationTools.CrosshairAction? {
        guard placesByCrosshair, let drawing else { return nil }
        return AnnotationTools.crosshairAction(drawing, placed: positions.count, closes: crosshairCloses)
    }

    /// Add point: what a tap at the crosshair does.
    func placeAtCrosshair() {
        guard let crosshair, let drawing else { return }
        let closes = crosshairCloses && !positions.isEmpty
        tap(closes ? positions[0] : crosshair, closes: closes)
        if !drawing.isText { Haptics.play(closes ? .success : .selection) }
    }

    /// A tap on the map while a drawing tool is armed: closing a polygon, typing, or a new point.
    func tap(_ position: [Double], closes: Bool = false, shift: Bool = false) {
        guard let drawing else { return }
        if closes, drawing == .polygon, canFinish { return commit() }
        if drawing.isText {
            typing = Typing(tool: drawing, position: position, annotationId: nil, text: "")
            return
        }
        let at = shift ? AnnotationGeometry.constrain(drawing, positions, position) : position
        if drawing == .isochrone {
            positions = [at]
            isochrone = nil
            onChange?()
            return requestIsochrone()
        }
        positions.append(at)
        onChange?()
        if AnnotationTools.autocompletes(drawing), positions.count >= drawing.minimum { return commit() }
        if drawing == .route { snapRoute() }
    }

    /// A placed point dragged before the shape is committed.
    func movePoint(_ index: Int, to position: [Double]) {
        guard positions.indices.contains(index) else { return }
        positions[index] = position
        onChange?()
        if drawing == .route { snapRoute() }
        if drawing == .isochrone { isochrone = nil; requestIsochrone() }
    }

    /// A finished freehand stroke, tidied; too short a stroke is dropped.
    func doodle(_ stroke: [[Double]]) {
        guard drawing == .doodle else { return }
        positions = AnnotationGeometry.smoothStroke(stroke)
        if canFinish { commit() } else { positions = [] }
    }

    /// Done: finishes an open-ended shape and stays on the tool.
    func finish() { commit() }

    private func commit() {
        guard let drawing, canFinish else { return }
        if drawing == .isochrone, isochrone == nil { return }
        var annotation = AnnotationTools.create(drawing, positions, style: style(drawing), routed: routed)
        if let isochrone { annotation.set("isochrone", isochrone) }
        positions = []
        routed = nil
        isochrone = nil
        onCommit?(annotation)
        onChange?()
    }

    /// Typing ends: a new mark with words commits; no words leaves nothing.
    func finishTyping(_ text: String) -> Typing? {
        guard var typing else { return nil }
        self.typing = nil
        typing.text = text
        if typing.annotationId == nil, !text.trimmingCharacters(in: .whitespacesAndNewlines).isEmpty {
            var annotation = AnnotationTools.create(typing.tool, [typing.position], style: style(typing.tool))
            annotation.label = text
            onCommit?(annotation)
        }
        return typing
    }

    // MARK: Style

    func setStyle(_ option: CanvasDrawStyle.Option, _ value: JSONValue?, for tool: AnnotationTool) {
        var next = style(tool)
        next[option.rawValue] = value
        styles[tool] = next
    }

    /// A selected mark's style becomes its tool's, so the next one matches.
    func adopt(_ annotation: CanvasAnnotation) {
        let next = CanvasDrawStyle.adopt(styles, annotation)
        if next != styles { styles = next }
    }

    func setRouteMode(_ mode: String) {
        guard mode != routeMode else { return }
        routeMode = mode
        if drawing == .route { snapRoute() }
    }

    func setIsochrone(mode: IsochroneMode? = nil, minutes: Int? = nil) {
        if let mode { isochroneMode = mode }
        isochroneMinutes = min(minutes ?? isochroneMinutes, Isochrone.maxMinutes(for: isochroneMode))
        if drawing == .isochrone, !positions.isEmpty { requestIsochrone() }
    }

    // MARK: History

    var snapshot: Snapshot { Snapshot(tool: tool, positions: positions, routed: routed, isochrone: isochrone) }

    func restore(_ snapshot: Snapshot) {
        if snapshot.tool != tool { cancelRequests() }
        tool = snapshot.tool
        positions = snapshot.positions
        routed = snapshot.routed
        isochrone = snapshot.isochrone
        if let tool, Slot.of(tool).tools.count > 1 { slotTools[Slot.of(tool)] = tool }
        if positions.count < 2 { routed = nil }
    }

    // MARK: Engines

    private func cancelRequests() {
        snapping?.cancel()
        reaching?.cancel()
        snapping = nil
        reaching = nil
        pending = false
    }

    /// Snaps through every waypoint; a miss keeps the last good path, and a newer ask supersedes this one.
    private func snapRoute() {
        snapping?.cancel()
        guard drawing == .route, positions.count >= 2 else {
            routed = nil
            return
        }
        let waypoints = positions, mode = routeMode
        pending = true
        snapping = Task { [weak self, snapper] in
            let path = try? await snapper.snap(waypoints, mode: mode)
            guard !Task.isCancelled, let self else { return }
            self.pending = false
            if let path { self.routed = path.routed(mode: mode) }
        }
    }

    /// `requestIsochrone`: one contour from the origin; its outermost band commits the mark.
    private func requestIsochrone() {
        reaching?.cancel()
        guard drawing == .isochrone, let origin = positions.first else { return }
        let request = IsochroneRequest(origin: Coordinates(lat: origin[1], lng: origin[0]), mode: isochroneMode,
                                       durations: [isochroneMinutes * 60], arriveBy: false)
        let minutes = isochroneMinutes
        pending = true
        reaching = Task { [weak self, isochrones] in
            let result = try? await isochrones.fetchBands(request)
            guard !Task.isCancelled, let self else { return }
            self.pending = false
            guard let result else {
                self.positions = []
                return self.banners.error(String(localized: "isochrone.errorGeneric"))
            }
            guard let geometry = result.bands.last?.geometry else {
                self.positions = []
                return self.banners.error(String(localized: "isochrone.unreachable"))
            }
            self.isochrone = Self.isochroneRecord(geometry, mode: request.mode, minutes: minutes)
            self.commit()
        }
    }

    /// A multi-part area is flattened into one polygon's rings, as the web does.
    static func isochroneRecord(_ geometry: IsochroneGeometry, mode: IsochroneMode, minutes: Int) -> JSONValue {
        let rings = geometry.polygons.flatMap { $0 }
        return .object(["geometry": .array(rings.map { .array($0.map { .array($0.map(JSONValue.number)) }) }),
                        "mode": .string(mode.rawValue), "minutes": .number(Double(minutes))])
    }
}
