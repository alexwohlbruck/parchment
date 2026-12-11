@preconcurrency import MapLibre
import UIKit

/// The editor's hands on the map (`useAnnotationEditing`, `useDrawingSurface`): taps that place points and erase,
/// handle drags, long-press lifts and the mark menu, doodles, and words typed on the map. What follows a finger is
/// painted on `CanvasDrawOverlay` and reaches the editor once, on release.
@MainActor
final class CanvasDrawLayers: NSObject {
    /// Hit sizes by input: a finger gets 17's touch targets, a pointer the web's.
    private struct Targets {
        var vertex: CGFloat, midpoint: CGFloat, close: CGFloat, erase: CGFloat, carry: CGFloat

        static let touch = Targets(vertex: 44, midpoint: 32, close: 22, erase: 44, carry: 32)
        static let pointer = Targets(vertex: 16, midpoint: 12, close: 12, erase: 12, carry: 8)
    }

    private enum Drag {
        case node(original: CanvasAnnotation, node: AnnotationNodes.Node)
        case draftPoint(Int)
        case doodle
        case lift(original: CanvasAnnotation, from: [Double])
    }

    private weak var mapView: MLNMapView?
    private let canvases: CanvasMapLayers
    private let overlay = CanvasDrawOverlay()
    private let typingField = CanvasTypingField()
    private let placement = PlacementAim()
    private let pan = UIPanGestureRecognizer()
    private let press = UILongPressGestureRecognizer()
    private lazy var menu = UIEditMenuInteraction(delegate: self)
    private var menuItems: [UIMenuElement] = []
    private var targets = Targets.touch
    private var touchStart: CGPoint?
    private var drag: Drag?
    private var moving: CanvasAnnotation?
    private var heldIndex: Int?
    private var stroke: [[Double]] = []
    private var lifted = false
    private var closeInRange = false
    private var applied: (armed: Bool, doodle: Bool) = (false, false)
    private var savedMinimumTouches: [ObjectIdentifier: Int] = [:]
    private var typingKey: CanvasDrawingStore.Typing?

    init(canvases: CanvasMapLayers) {
        self.canvases = canvases
        super.init()
    }

    private var editor: CanvasEditorStore? { CanvasMapStore.shared.editing }

    func install(on mapView: MLNMapView) {
        self.mapView = mapView
        overlay.frame = mapView.bounds
        overlay.autoresizingMask = [.flexibleWidth, .flexibleHeight]
        mapView.addSubview(overlay)
        placement.install(on: mapView) { [weak self] mode in
            guard let drawing = self?.editor?.drawing, drawing.placementMode != mode else { return }
            drawing.placementMode = mode
        }
        typingField.isHidden = true
        typingField.onFinish = { [weak self] text in
            self?.typingKey = nil
            self?.editor?.finishTyping(text)
        }

        pan.addTarget(self, action: #selector(dragged(_:)))
        pan.maximumNumberOfTouches = 1
        pan.delegate = self
        for case let other as UIPanGestureRecognizer in mapView.gestureRecognizers ?? [] { other.require(toFail: pan) }
        mapView.addGestureRecognizer(pan)

        press.addTarget(self, action: #selector(pressed(_:)))
        press.minimumPressDuration = 0.4
        press.delegate = self
        mapView.addGestureRecognizer(press)
        mapView.addInteraction(menu)
        NotificationCenter.default.addObserver(self, selector: #selector(keyboardWillShow(_:)), name: UIResponder.keyboardWillShowNotification, object: nil)
        observe()
    }

    // MARK: State

    private func observe() {
        withObservationTracking { sync() } onChange: { [weak self] in
            Task { @MainActor in self?.observe() }
        }
    }

    /// Reads what the overlay and the gestures depend on; runs on discrete changes only.
    private func sync() {
        let editor = editor
        let tool = editor?.drawing.tool
        _ = editor?.drawing.positions
        _ = editor?.drawing.routed
        _ = editor?.drawing.pending
        _ = editor?.selectedId
        _ = editor?.body
        _ = editor?.suppressedId
        _ = editor?.drawing.placementMode
        _ = editor?.drawing.typing
        _ = CanvasMapStore.shared.toolbarHeight
        _ = MapStore.shared.visibleArea
        setGestures(armed: tool != nil, doodle: tool == .doodle)
        let typing = editor?.drawing.typing
        if typing != typingKey {
            typingKey = typing
            if let typing {
                if typingField.superview == nil, let host = mapView?.window { host.addSubview(typingField) }
                typingField.begin(typing)
            } else {
                typingField.cancel()
            }
        }
        overlay.isHidden = editor == nil
        cameraDidChange()
    }

    /// A tool takes double taps and one-finger zoom from the map; Doodle takes the one-finger pan too.
    private func setGestures(armed: Bool, doodle: Bool) {
        guard let mapView, applied != (armed, doodle) else { return }
        applied = (armed, doodle)
        for recognizer in mapView.gestureRecognizers ?? [] where recognizer !== pan && recognizer !== press {
            if let tap = recognizer as? UITapGestureRecognizer, tap.numberOfTapsRequired == 2 { tap.isEnabled = !armed }
            if let zoom = recognizer as? UILongPressGestureRecognizer, zoom.numberOfTapsRequired == 1 { zoom.isEnabled = !armed }
            if let mapPan = recognizer as? UIPanGestureRecognizer, mapPan.delegate === mapView {
                let id = ObjectIdentifier(mapPan)
                if doodle, !UIPencilInteraction.prefersPencilOnlyDrawing {
                    if savedMinimumTouches[id] == nil { savedMinimumTouches[id] = mapPan.minimumNumberOfTouches }
                    mapPan.minimumNumberOfTouches = max(2, mapPan.minimumNumberOfTouches)
                } else if let saved = savedMinimumTouches.removeValue(forKey: id) {
                    mapPan.minimumNumberOfTouches = saved
                }
            }
        }
        pan.allowedTouchTypes = doodle && UIPencilInteraction.prefersPencilOnlyDrawing
            ? [NSNumber(value: UITouch.TouchType.pencil.rawValue)]
            : [UITouch.TouchType.direct, .pencil, .indirectPointer].map { NSNumber(value: $0.rawValue) }
    }

    // MARK: Scene

    /// Re-projects the overlay and the typing field; runs on every camera and drag frame.
    func cameraDidChange() {
        guard let editor, mapView != nil else {
            placement.aim(false)
            return
        }
        aim(editor.drawing)
        overlay.render(scene(editor), project: project)
        if let typing = editor.drawing.typing, let point = project(typing.position), let host = typingField.superview, let mapView {
            typingField.place(at: host.convert(point, from: mapView))
        }
    }

    /// Points the crosshair at the middle of the map above the toolbar while touch places the armed tool's points.
    private func aim(_ drawing: CanvasDrawingStore) {
        let target = placement.aim(drawing.placesByCrosshair && drag == nil, bottomCover: CanvasMapStore.shared.toolbarHeight)
        drawing.aim(target?.position, closes: target.map { closes(drawing, at: $0.point) } ?? false)
    }

    /// A tap here would close the polygon on its first point.
    private func closes(_ drawing: CanvasDrawingStore, at point: CGPoint) -> Bool {
        let positions = drawing.positions
        guard drawing.drawing == .polygon, positions.count >= AnnotationTool.polygon.minimum, let first = project(positions[0]) else { return false }
        return distance(first, point) <= targets.close
    }

    private func scene(_ editor: CanvasEditorStore) -> CanvasDrawOverlay.Scene {
        var scene = CanvasDrawOverlay.Scene()
        let drawing = editor.drawing
        if let tool = drawing.drawing {
            scene.color = ThemeColor.hex(drawing.color)
            scene.pending = drawing.pending
            if tool == .doodle {
                if stroke.count >= 2 { scene.shape = AnnotationTools.create(.doodle, stroke, style: drawing.style(.doodle), id: "annotation-draft") }
                return scene
            }
            var positions = drawing.positions
            if case .draftPoint(let index)? = drag, let moved = moving?.positions[safe: index] { positions[index] = moved }
            if var draft = drawing.draft {
                draft.positions = positions
                scene.shape = tool == .isochrone ? nil : draft
            }
            if tool == .polygon, positions.count >= 2 { scene.guide = [positions[positions.count - 1], positions[0]] }
            if let aimed = drawing.crosshair, let last = positions.last, [.line, .route, .polygon].contains(tool), !drawing.crosshairCloses {
                scene.guide = [last, aimed]
            }
            scene.handles = positions.enumerated().map { index, position in
                CanvasDrawOverlay.Handle(position: position, kind: .vertex, held: heldIndex == index,
                                         ringed: tool == .polygon && index == 0 && positions.count >= tool.minimum)
            }
            return scene
        }
        guard drawing.tool == nil, let mark = moving ?? editor.selectedAnnotation else { return scene }
        scene.color = ThemeColor.hex(mark.color ?? AnnotationStyle.defaultColor)
        if moving != nil { scene.shape = mark }
        guard !mark.tool.isText, !lifted else { return scene }
        scene.handles = AnnotationNodes.nodes(mark).enumerated().map { index, node in
            CanvasDrawOverlay.Handle(position: node.position, kind: .vertex, held: heldIndex == index)
        }
        if moving == nil { scene.handles += AnnotationNodes.midpoints(mark).map { CanvasDrawOverlay.Handle(position: $0.position, kind: .midpoint) } }
        return scene
    }

    // MARK: Projection

    private var project: CanvasDrawOverlay.Project {
        { [weak mapView] p in
            guard let mapView else { return nil }
            let coordinate = CLLocationCoordinate2D(latitude: p[1], longitude: p[0])
            return mapView.isCoordinateOccluded(coordinate) ? nil : mapView.convert(coordinate, toPointTo: mapView)
        }
    }

    private func position(_ point: CGPoint) -> [Double] {
        guard let mapView else { return [0, 0] }
        let c = mapView.convert(point, toCoordinateFrom: mapView)
        return [c.longitude, c.latitude]
    }

    private func distance(_ a: CGPoint, _ b: CGPoint) -> CGFloat { hypot(a.x - b.x, a.y - b.y) }

    /// The nearest placed point within the vertex target.
    private func draftPoint(at point: CGPoint) -> Int? {
        guard let editor, editor.drawing.drawing != .doodle else { return nil }
        return editor.drawing.positions.enumerated().compactMap { index, p in project(p).map { (index, distance($0, point)) } }
            .filter { $0.1 <= targets.vertex / 2 }.min { $0.1 < $1.1 }?.0
    }

    /// `hitTest`: vertices before midpoints, the nearest within each one's target.
    private func node(at point: CGPoint) -> AnnotationNodes.Node? {
        guard let mark = editor?.selectedAnnotation, editor?.drawing.tool == nil, !mark.tool.isText else { return nil }
        func nearest(_ nodes: [AnnotationNodes.Node], within size: CGFloat) -> AnnotationNodes.Node? {
            nodes.compactMap { node in project(node.position).map { (node, distance($0, point)) } }
                .filter { $0.1 <= size / 2 }.min { $0.1 < $1.1 }?.0
        }
        return nearest(AnnotationNodes.nodes(mark), within: targets.vertex) ?? nearest(AnnotationNodes.midpoints(mark), within: targets.midpoint)
    }

    // MARK: Taps

    /// Takes a tap while a tool is armed, while typing, or on a selected mark's vertex; false lets the canvas pick.
    func tap(at point: CGPoint, shift: Bool) -> Bool {
        guard let editor else { return false }
        if typingField.isTyping {
            if let mapView, let host = typingField.superview, !typingField.frame.contains(host.convert(point, from: mapView)) { typingField.finish() }
            return true
        }
        let drawing = editor.drawing
        if drawing.tool == .erase {
            if let id = canvases.mark(at: point, hitSize: targets.erase) { drawing.onErase?(id) }
            return true
        }
        if let tool = drawing.drawing {
            guard tool != .doodle else { return true }
            let positions = drawing.positions
            if closes(drawing, at: point) {
                drawing.tap(positions[0], closes: true)
                Haptics.play(.success)
                return true
            }
            if [.line, .route, .polygon].contains(tool), draftPoint(at: point) != nil { return true }
            drawing.tap(position(point), shift: shift)
            if !tool.isText { Haptics.play(.selection) }
            return true
        }
        if let node = node(at: point), node.kind == .vertex, let mark = editor.selectedAnnotation {
            if AnnotationNodes.remove(mark, at: node.index) != nil {
                let id = mark.id, index = node.index
                showMenu(at: point, [UIAction(title: String(localized: "canvases.annotations.removePoint"), image: UIImage(systemName: "trash"),
                                              attributes: .destructive) { [weak self] _ in self?.editor?.removePoint(id, at: index) }])
            }
            return true
        }
        return false
    }

    // MARK: Dragging

    @objc private func dragged(_ recognizer: UIPanGestureRecognizer) {
        guard let mapView, let editor, let drag else { return }
        let point = recognizer.location(in: mapView)
        let at = position(point)
        switch recognizer.state {
        case .began, .changed:
            move(drag, to: at, point: point, editor: editor)
        case .ended:
            move(drag, to: at, point: point, editor: editor)
            land(drag, editor: editor)
        default:
            cancelDrag(editor: editor)
        }
    }

    private func begin(_ next: Drag, at point: CGPoint, editor: CanvasEditorStore) {
        drag = next
        switch next {
        case .node(let original, let node):
            moving = original
            heldIndex = node.kind == .midpoint ? nil : AnnotationNodes.nodes(original).firstIndex { $0.index == node.index && $0.kind == node.kind }
            if node.kind == .midpoint {
                moving = AnnotationNodes.insert(original, at: node.index, node.position)
                heldIndex = node.index
            }
            editor.hold(original.id)
            Haptics.play(.selection)
        case .draftPoint(let index):
            moving = editor.drawing.draft
            heldIndex = index
            Haptics.play(.selection)
        case .doodle:
            stroke = [position(point)]
        case .lift(let original, _):
            moving = original
            lifted = true
            mapView?.isScrollEnabled = false
            editor.hold(original.id)
            UIImpactFeedbackGenerator(style: .medium).impactOccurred()
        }
        cameraDidChange()
    }

    private func move(_ drag: Drag, to at: [Double], point: CGPoint, editor: CanvasEditorStore) {
        switch drag {
        case .node(let original, let node):
            let base = node.kind == .midpoint ? AnnotationNodes.insert(original, at: node.index, node.position) : original
            let held = node.kind == .midpoint ? AnnotationNodes.Node(index: node.index, position: node.position, kind: .vertex) : node
            moving = AnnotationNodes.move(base, held, to: at)
        case .draftPoint(let index):
            guard var draft = moving else { return }
            var positions = draft.positions
            guard positions.indices.contains(index) else { return }
            positions[index] = at
            draft.positions = positions
            moving = draft
            if editor.drawing.drawing == .polygon, index == positions.count - 1, positions.count >= 3, let first = project(positions[0]) {
                let inRange = distance(first, point) <= targets.close
                if inRange, !closeInRange { Haptics.play(.selection) }
                closeInRange = inRange
            }
        case .doodle:
            stroke.append(at)
        case .lift(let original, let from):
            moving = AnnotationNodes.translate(original, from: from, to: at)
        }
        cameraDidChange()
    }

    private func land(_ drag: Drag, editor: CanvasEditorStore) {
        let landed = moving
        switch drag {
        case .node(let original, _):
            if let landed { editor.reshape(landed, from: original) }
        case .draftPoint(let index):
            if let p = landed?.positions[safe: index] { editor.drawing.movePoint(index, to: p) }
        case .doodle:
            editor.drawing.doodle(stroke)
        case .lift(let original, _):
            if let landed { editor.reshape(landed, from: original) }
        }
        reset()
    }

    /// A cancelled touch puts everything back; the mark never stays held out of the style.
    private func cancelDrag(editor: CanvasEditorStore) {
        editor.hold(nil)
        reset()
    }

    private func reset() {
        drag = nil
        moving = nil
        heldIndex = nil
        stroke = []
        lifted = false
        closeInRange = false
        mapView?.isScrollEnabled = true
        cameraDidChange()
    }

    // MARK: Long press

    @objc private func pressed(_ recognizer: UILongPressGestureRecognizer) {
        guard let mapView, let editor else { return }
        let point = recognizer.location(in: mapView)
        switch recognizer.state {
        case .began:
            guard let start = touchStart, let id = canvases.mark(at: start, hitSize: targets.carry), let mark = editor.annotation(id) else { return }
            if editor.selectedId != id { editor.selectedId = id }
            pressStart = (mark, position(start), start)
        case .changed:
            guard let pressStart else { return }
            if drag == nil, distance(point, pressStart.point) > 8 {
                begin(.lift(original: pressStart.mark, from: pressStart.from), at: point, editor: editor)
            }
            if let drag { move(drag, to: position(point), point: point, editor: editor) }
        case .ended:
            defer { pressStart = nil }
            if let drag {
                land(drag, editor: editor)
            } else if let mark = pressStart?.mark {
                showMarkMenu(mark, at: point)
            }
        default:
            pressStart = nil
            if drag != nil { cancelDrag(editor: editor) }
        }
    }

    private var pressStart: (mark: CanvasAnnotation, from: [Double], point: CGPoint)?

    /// Edit text, Rename, Zoom to and Delete, above the mark as Freeform does.
    private func showMarkMenu(_ mark: CanvasAnnotation, at point: CGPoint) {
        let id = mark.id
        var items: [UIMenuElement] = []
        if mark.tool.isText {
            items.append(UIAction(title: String(localized: "canvases.annotations.editText"), image: UIImage(systemName: "character.cursor.ibeam")) { [weak self] _ in
                self?.editor?.editText(id)
            })
        }
        items.append(UIAction(title: String(localized: "canvases.annotations.rename"), image: UIImage(systemName: "pencil")) { [weak self] _ in
            self?.editor?.focusesName = true
            self?.editor?.pageMarkId = id
        })
        items.append(UIAction(title: String(localized: "canvases.annotations.zoomTo"), image: UIImage(systemName: "scope")) { [weak self] _ in
            self?.editor?.zoom(to: id)
        })
        items.append(UIAction(title: String(localized: "canvases.annotations.remove"), image: UIImage(systemName: "trash"), attributes: .destructive) { [weak self] _ in
            self?.editor?.erase(id)
        })
        showMenu(at: point, items)
    }

    private func showMenu(at point: CGPoint, _ items: [UIMenuElement]) {
        menuItems = items
        menu.presentEditMenu(with: UIEditMenuConfiguration(identifier: nil, sourcePoint: point))
    }

    // MARK: Keyboard

    /// Scrolls the map so the field being typed in sits above the keyboard.
    @objc private func keyboardWillShow(_ note: Notification) {
        guard let mapView, typingField.isTyping, let window = mapView.window,
              let frame = (note.userInfo?[UIResponder.keyboardFrameEndUserInfoKey] as? NSValue)?.cgRectValue else { return }
        let keyboardTop = mapView.convert(window.convert(frame, from: nil), from: window).minY
        guard let host = typingField.superview else { return }
        let overlap = mapView.convert(typingField.frame, from: host).maxY + 16 - keyboardTop
        guard overlap > 0 else { return }
        let centre = CGPoint(x: mapView.bounds.midX, y: mapView.bounds.midY + overlap)
        mapView.setCenter(mapView.convert(centre, toCoordinateFrom: mapView), animated: true)
    }
}

extension CanvasDrawLayers: UIGestureRecognizerDelegate {
    func gestureRecognizer(_ recognizer: UIGestureRecognizer, shouldReceive touch: UITouch) -> Bool {
        guard let mapView else { return true }
        if recognizer === pan || recognizer === press {
            if case .doodle? = drag, recognizer === pan {
                stroke = []
                pan.isEnabled = false
                pan.isEnabled = true
                return false
            }
            touchStart = touch.location(in: mapView)
            targets = touch.type == .indirectPointer ? .pointer : .touch
        }
        return true
    }

    /// A drag starts on a handle, a placed point, a lifted mark under a pointer, or anywhere with Doodle armed.
    func gestureRecognizerShouldBegin(_ recognizer: UIGestureRecognizer) -> Bool {
        guard let editor, let start = touchStart, !typingField.isTyping else { return false }
        if recognizer === press {
            return editor.drawing.tool == nil && canvases.mark(at: start, hitSize: targets.carry) != nil
        }
        guard recognizer === pan else { return true }
        if editor.drawing.tool == .doodle {
            begin(.doodle, at: start, editor: editor)
            return true
        }
        if let index = draftPoint(at: start) {
            begin(.draftPoint(index), at: start, editor: editor)
            return true
        }
        if let node = node(at: start), let mark = editor.selectedAnnotation {
            begin(.node(original: mark, node: node), at: start, editor: editor)
            return true
        }
        if targets.vertex == Targets.pointer.vertex, editor.drawing.tool == nil, let mark = editor.selectedAnnotation,
           canvases.mark(at: start, hitSize: targets.carry) == mark.id {
            begin(.lift(original: mark, from: position(start)), at: start, editor: editor)
            return true
        }
        return false
    }

    func gestureRecognizer(_ recognizer: UIGestureRecognizer, shouldRecognizeSimultaneouslyWith other: UIGestureRecognizer) -> Bool {
        false
    }
}

extension CanvasDrawLayers: UIEditMenuInteractionDelegate {
    func editMenuInteraction(_ interaction: UIEditMenuInteraction, menuFor configuration: UIEditMenuConfiguration,
                             suggestedActions: [UIMenuElement]) -> UIMenu? {
        UIMenu(children: menuItems)
    }
}

private extension Array {
    subscript(safe index: Int) -> Element? { indices.contains(index) ? self[index] : nil }
}
