import Observation
import ParchmentKit
import UIKit

/// The map tools (`map-tools.store.ts`): which one is open, Measure's points and history, the Circle, and how points
/// are placed. Travel time's state lives in `IsochroneStore`.
@Observable
final class MapToolsStore {
    static var shared: MapToolsStore { WindowRegistry.shared.active.mapTools }

    enum Tool: Equatable { case none, measure, radius, isochrone }

    /// A handle on the map: a measure point, the circle's centre or edge, or the travel-time origin.
    enum Dot: Equatable, Hashable {
        case measure(Int)
        case radiusCenter, radiusEdge
        case origin
    }

    /// What the placing button says and whether it can act.
    enum Placing: Equatable {
        case addPoint(enabled: Bool)
        case setCenter, setRadius, startHere
    }

    private(set) var activeTool: Tool = .none
    var placementMode: PlacementMode = .crosshair
    var units = MeasureUnits(system: .metric)

    private(set) var measurePoints: [Coordinates] = []
    private var history: [[Coordinates]] = []
    private var historyIndex = -1
    /// A dot being dragged, which the line and readouts follow before anything is recorded.
    private(set) var drag: (dot: Dot, to: Coordinates)?

    private(set) var radiusCenter: Coordinates?
    private(set) var radiusEdge: Coordinates?
    private(set) var radiusMeters: Double = 0
    private(set) var radiusConfirmed = false

    /// Whether placing at the crosshair would do anything to a closed loop.
    private(set) var crosshairActs = true
    /// Where the crosshair points, kept current through every camera move.
    @ObservationIgnored private(set) var crosshair: Measure.Click?
    /// The tool sheet's top edge in screen points while it shows.
    var sheetTop: CGFloat?
    /// The map's projection, for placing from the sheet's button and the menu.
    @ObservationIgnored var project: Measure.Project = { _ in nil }

    let isochrone: IsochroneStore
    @ObservationIgnored private let appStore: AppStore
    @ObservationIgnored private let router: Router

    init(isochrone: IsochroneStore, appStore: AppStore = .shared, router: Router) {
        self.isochrone = isochrone
        self.appStore = appStore
        self.router = router
    }

    var isMeasureClosed: Bool { Measure.isClosed(measurePoints) }
    var canUndo: Bool { historyIndex > 0 }
    var canRedo: Bool { historyIndex < history.count - 1 }

    /// Taken down, with its state kept, while guidance or another chrome-less route covers the map.
    var isShown: Bool {
        activeTool != .none && ![.immersive, .hiddenUI].contains(router.route.container)
    }

    var thresholds: Measure.Thresholds { .for(placementMode) }

    /// The points with a dragged one in its new place; a closed loop's repeat moves with its first point.
    var effectiveMeasurePoints: [Coordinates] {
        guard case .measure(let index)? = drag?.dot, let to = drag?.to, measurePoints.indices.contains(index) else { return measurePoints }
        var points = measurePoints
        points[index] = to
        if isMeasureClosed {
            if index == 0 { points[points.count - 1] = to }
            if index == points.count - 1 { points[0] = to }
        }
        return points
    }

    var distanceMeters: Double { Measure.pathLength(effectiveMeasurePoints) }

    var areaSquareMeters: Double {
        let points = effectiveMeasurePoints
        return isMeasureClosed && points.count >= 3 ? Measure.polygonArea(points) : 0
    }

    var effectiveRadiusCenter: Coordinates? {
        if drag?.dot == .radiusCenter { return drag?.to }
        return radiusCenter
    }

    /// The dots on the map in order; a closed loop doesn't draw its repeat.
    var dots: [(dot: Dot, at: Coordinates)] {
        switch activeTool {
        case .none: return []
        case .measure:
            let points = effectiveMeasurePoints
            let shown = isMeasureClosed ? points.dropLast() : points[...]
            return shown.enumerated().map { (.measure($0.offset), $0.element) }
        case .radius:
            guard let center = effectiveRadiusCenter else { return [] }
            var out: [(Dot, Coordinates)] = [(.radiusCenter, center)]
            if radiusConfirmed, let edge = effectiveRadiusEdge { out.append((.radiusEdge, edge)) }
            return out
        case .isochrone:
            return isochrone.origin.map { [(.origin, $0)] } ?? []
        }
    }

    var placing: Placing? {
        switch activeTool {
        case .none: nil
        case .measure: .addPoint(enabled: !isMeasureClosed || crosshairActs)
        case .radius: radiusCenter == nil ? .setCenter : radiusConfirmed ? nil : .setRadius
        case .isochrone: .startHere
        }
    }

    // MARK: Opening and closing

    /// Clears every other tool; the panel's units start on the app's setting again.
    func setActiveTool(_ tool: Tool, input: PlacementMode.Input? = nil) {
        if tool != .none, tool != activeTool {
            placementMode = .for(input, media: .init(anyFine: false, primaryCoarse: true))
            units = MeasureUnits(system: appStore.unitSystem)
        }
        activeTool = tool
        drag = nil
        if tool != .measure { clearMeasure() }
        if tool != .radius { clearRadius() }
        if tool != .isochrone { isochrone.clear() }
    }

    func close() { setActiveTool(.none) }

    // MARK: Measure

    func clearMeasure() {
        measurePoints = []
        history = []
        historyIndex = -1
    }

    func setMeasurePoints(_ points: [Coordinates]) {
        measurePoints = points
    }

    /// The first push records the empty start too, so undoing the first point returns to empty.
    func pushMeasureState(_ points: [Coordinates]) {
        if history.isEmpty, historyIndex == -1 {
            history = [[], points]
            historyIndex = 1
        } else {
            history = Array(history.prefix(historyIndex + 1)) + [points]
            historyIndex = history.count - 1
        }
        measurePoints = points
    }

    func undo() {
        guard historyIndex > 0 else { return }
        historyIndex -= 1
        measurePoints = history[historyIndex]
        announce()
    }

    func redo() {
        guard historyIndex < history.count - 1 else { return }
        historyIndex += 1
        measurePoints = history[historyIndex]
        announce()
    }

    // MARK: Circle

    func setRadiusCenter(_ center: Coordinates?) {
        radiusCenter = center
        if center == nil {
            radiusEdge = nil
            radiusMeters = 0
            radiusConfirmed = false
        }
    }

    func setRadiusEdge(_ edge: Coordinates?) { radiusEdge = edge }
    func setRadiusMeters(_ meters: Double) { radiusMeters = meters }
    func confirmRadius() { radiusConfirmed = true }

    func clearRadius() {
        radiusCenter = nil
        radiusEdge = nil
        radiusMeters = 0
        radiusConfirmed = false
    }

    private func metersFromCenter(_ point: Coordinates) -> Double {
        guard let center = radiusCenter else { return 0 }
        return GeoLine.haversineMeters(center.lat, center.lng, point.lat, point.lng)
    }

    // MARK: Map input

    /// A single tap on the map while a tool is open; nothing under it opens.
    func tap(_ click: Measure.Click, project: Measure.Project) {
        switch activeTool {
        case .none: return
        case .measure:
            let closed = isMeasureClosed
            guard let next = MeasureClick.nextPoints(measurePoints, click, project: project, isClosed: closed, thresholds: thresholds)
            else { return }
            pushMeasureState(next)
            Haptics.play(!closed && Measure.isClosed(next) ? .success : .selection)
            announce()
        case .radius:
            if radiusCenter == nil {
                setRadiusCenter(click.coordinate)
                Haptics.play(.selection)
            } else if !radiusConfirmed {
                radiusEdge = click.coordinate
                radiusMeters = metersFromCenter(click.coordinate)
                radiusConfirmed = true
                Haptics.play(.success)
                announce()
            }
        case .isochrone:
            isochrone.setOrigin(click.coordinate)
            Haptics.play(.selection)
        }
    }

    /// The placing button: a tap at the crosshair, or reopening a closed loop when the crosshair sits on its start.
    func placeAtCrosshair() {
        guard let crosshair else { return }
        if activeTool == .measure {
            let action = MeasureClick.crosshairAction(measurePoints, at: crosshair, project: project, thresholds: thresholds)
            guard let next = action.next else { return }
            pushMeasureState(next)
            Haptics.play(action == .close(next) ? .success : action == .open(next) ? .light : .selection)
            return announce()
        }
        tap(crosshair, project: project)
    }

    /// A tap at a coordinate, as the debug launch places points.
    func tap(at coordinate: Coordinates) {
        guard let point = project(coordinate) else { return }
        tap(Measure.Click(coordinate: coordinate, point: point), project: project)
    }

    /// The camera moved the crosshair: Circle's radius follows it until confirmed, and a closed loop says whether
    /// the button would insert.
    func crosshairMoved(_ click: Measure.Click?, project: Measure.Project) {
        crosshair = click
        guard placementMode == .crosshair, let click else { return }
        switch activeTool {
        case .radius where radiusCenter != nil && !radiusConfirmed && drag == nil:
            let meters = metersFromCenter(click.coordinate)
            if meters != radiusMeters { radiusMeters = meters }
        case .measure where isMeasureClosed:
            let acts = MeasureClick.crosshairAction(measurePoints, at: click, project: project, thresholds: thresholds) != .none
            if acts != crosshairActs { crosshairActs = acts }
        default:
            break
        }
    }

    // MARK: Dots

    /// Measure: the first dot closes or reopens the loop, any other is removed. Circle: the centre clears it.
    /// Travel time: the origin is removed.
    func tapDot(_ dot: Dot) {
        switch dot {
        case .measure(let index):
            if index == 0 {
                if isMeasureClosed {
                    pushMeasureState(Array(measurePoints.dropLast()))
                    Haptics.play(.light)
                } else if measurePoints.count >= 3 {
                    pushMeasureState(measurePoints + [measurePoints[0]])
                    Haptics.play(.success)
                } else {
                    return removePoint(0)
                }
            } else {
                return removePoint(index)
            }
            announce()
        case .radiusCenter:
            setRadiusCenter(nil)
            Haptics.play(.light)
        case .radiusEdge:
            break
        case .origin:
            isochrone.setOrigin(nil)
            Haptics.play(.light)
        }
    }

    func removePoint(_ index: Int) {
        guard measurePoints.indices.contains(index) else { return }
        var points = measurePoints
        let closed = isMeasureClosed
        points.remove(at: index)
        if closed, index == 0, let first = points.first { points[points.count - 1] = first }
        if Measure.isClosed(measurePoints), points.count < 4 { points = Array(points.dropLast()) }
        pushMeasureState(points)
        Haptics.play(.light)
        announce()
    }

    /// Whether a dot can be picked up: Circle's edge and centre only once confirmed.
    func canDrag(_ dot: Dot) -> Bool {
        switch dot {
        case .measure, .origin: true
        case .radiusCenter, .radiusEdge: radiusConfirmed
        }
    }

    func beginDrag(_ dot: Dot, at point: Coordinates) {
        drag = (dot, point)
        Haptics.play(.selection)
    }

    func moveDrag(to point: Coordinates) {
        guard let dot = drag?.dot else { return }
        drag = (dot, point)
        switch dot {
        case .radiusEdge:
            radiusEdge = point
            radiusMeters = metersFromCenter(point)
        default:
            break
        }
    }

    /// Release records one step; a cancelled drag puts the dot back.
    func endDrag(cancelled: Bool) {
        guard let (dot, to) = drag else { return }
        drag = nil
        guard !cancelled else { return }
        switch dot {
        case .measure:
            drag = (dot, to)
            let points = effectiveMeasurePoints
            drag = nil
            pushMeasureState(points)
            announce()
        case .radiusCenter:
            guard let center = radiusCenter else { return }
            if let edge = radiusEdge {
                radiusEdge = Coordinates(lat: edge.lat + to.lat - center.lat, lng: edge.lng + to.lng - center.lng)
            }
            radiusCenter = to
        case .radiusEdge:
            radiusEdge = to
            radiusMeters = metersFromCenter(to)
            announce()
        case .origin:
            isochrone.setOrigin(to)
        }
    }

    /// A centre being dragged carries the edge with it.
    var effectiveRadiusEdge: Coordinates? {
        guard drag?.dot == .radiusCenter, let to = drag?.to, let center = radiusCenter, let edge = radiusEdge else { return radiusEdge }
        return Coordinates(lat: edge.lat + to.lat - center.lat, lng: edge.lng + to.lng - center.lng)
    }

    // MARK: From the map menu

    /// Distance starts a measurement, or adds to the open one as a tap at the pressed point would.
    func measureFromMenu(_ click: Measure.Click, input: PlacementMode.Input, project: Measure.Project) {
        guard activeTool == .measure else {
            setActiveTool(.measure, input: input)
            pushMeasureState([click.coordinate])
            return
        }
        if let next = MeasureClick.nextPoints(measurePoints, click, project: project, isClosed: isMeasureClosed, thresholds: thresholds) {
            pushMeasureState(next)
        }
    }

    func circleFromMenu(_ point: Coordinates, input: PlacementMode.Input) {
        setActiveTool(.radius, input: input)
        setRadiusCenter(point)
    }

    /// Activating clears the isochrone store, so the origin is set after.
    func travelTimeFromMenu(_ point: Coordinates, input: PlacementMode.Input) {
        setActiveTool(.isochrone, input: input)
        isochrone.setOrigin(point)
    }

    // MARK: Accessibility

    /// The prominent value, as the panel shows it.
    var prominentReadout: String? {
        switch activeTool {
        case .measure:
            if isMeasureClosed { return units.area(areaSquareMeters, locale: Self.locale).map { "\(t("measure.area")), \($0)" } }
            return units.distance(distanceMeters, locale: Self.locale).map { "\(t("measure.distance")), \($0)" }
        case .radius:
            return radiusConfirmed ? units.distance(radiusMeters, locale: Self.locale).map { "\(t("radius.radius")), \($0)" } : nil
        default:
            return nil
        }
    }

    static var locale: Locale { Locale(identifier: Locale.preferredLanguages.first ?? "en-US") }

    private func announce() {
        guard UIAccessibility.isVoiceOverRunning, let text = prominentReadout else { return }
        UIAccessibility.post(notification: .announcement, argument: text)
    }
}

/// 17's haptics table for placing, closing, grabbing and removing.
enum Haptics {
    enum Kind { case selection, success, light }

    static func play(_ kind: Kind) {
        switch kind {
        case .selection: UISelectionFeedbackGenerator().selectionChanged()
        case .success: UINotificationFeedbackGenerator().notificationOccurred(.success)
        case .light: UIImpactFeedbackGenerator(style: .light).impactOccurred()
        }
    }
}
