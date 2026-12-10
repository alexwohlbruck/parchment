import CoreGraphics
import Foundation
import Observation
import ParchmentKit

/// One open canvas (`CanvasEditor.vue`): the working copy, what is selected, autosave and its status, the map
/// appearance it asks for and the camera it opens to. The map draws the working copy through `CanvasMapStore`.
@Observable
final class CanvasEditorStore {
    enum Phase: Equatable { case loading, ready, notFound, failed }
    enum SaveStatus: Equatable { case saved, saving, savedLocally }

    let id: String
    private(set) var phase = Phase.loading
    private(set) var canvas: SavedCanvas?
    private(set) var body = CanvasBody.empty
    private(set) var status = SaveStatus.saved
    /// The selected row: a layer, mark or group, which also says where new things are filed.
    var selectedId: String? {
        didSet {
            guard selectedId != oldValue else { return }
            if let selectedAnnotation { drawing.adopt(selectedAnnotation) }
            if pageMarkId != nil, pageMarkId != selectedId { pageMarkId = selectedAnnotation == nil || drawing.isArmed ? nil : selectedId }
            publish()
        }
    }
    /// The mark whose page is pushed in the sheet.
    var pageMarkId: String?
    /// The data layer whose settings or attribute table is pushed in the sheet.
    var settingsLayerId: String?
    var tableLayerId: String?
    /// A page of the editor's own is pushed, so the editor stays open beneath it.
    var hasPage: Bool { pageMarkId != nil || settingsLayerId != nil || tableLayerId != nil }
    /// Whether the mark page opens with its name field focused.
    var focusesName = false
    /// A field in the sheet has the keyboard, so the single-key shortcuts stand down.
    var textFocused = false
    /// The row just added, which the stack scrolls to and highlights for a moment.
    private(set) var freshId: String?
    /// A mark held out of the style while the overlay draws it moving.
    private(set) var suppressedId: String?
    let drawing = CanvasDrawingStore()
    private(set) var canUndo = false
    private(set) var canRedo = false
    /// A tapped feature's callout.
    private(set) var inspected: (feature: CanvasInspection.Feature, at: Coordinates)?

    @ObservationIgnored private var saved = CanvasBody.empty
    @ObservationIgnored private var version = 0
    @ObservationIgnored private var versions = 0
    @ObservationIgnored private var history = CanvasHistory(Snapshot(body: .empty, version: 0, drawing: .init(tool: nil, positions: [])),
                                                            unchanged: Snapshot.unchanged)
    @ObservationIgnored private var restoring = false
    @ObservationIgnored private var releaseUndo: (() -> Void)?
    @ObservationIgnored private var freshReset: Task<Void, Never>?
    @ObservationIgnored private var resnaps: [String: Task<Void, Never>] = [:]
    @ObservationIgnored private var saving: Task<Void, Never>?
    @ObservationIgnored private var saveAgain = false
    @ObservationIgnored private var debounce: Task<Void, Never>?
    @ObservationIgnored private let store: CanvasesStore
    @ObservationIgnored let map: CanvasMapStore
    @ObservationIgnored let banners: BannerStore

    static let saveDebounce: Duration = .milliseconds(900)

    init(id: String, store: CanvasesStore = .shared, map: CanvasMapStore = .shared, banners: BannerStore = .shared) {
        self.id = id
        self.store = store
        self.map = map
        self.banners = banners
        drawing.onCommit = { [weak self] in self?.commit($0) }
        drawing.onErase = { [weak self] in self?.erase($0) }
        drawing.onChange = { [weak self] in self?.record() }
    }

    nonisolated struct Snapshot {
        var body: CanvasBody
        var version: Int
        var drawing: CanvasDrawingStore.Snapshot

        /// Identity by the body's version counter, so a 4 MB body is never compared deeply.
        static func unchanged(_ a: Snapshot, _ b: Snapshot) -> Bool { a.version == b.version && a.drawing == b.drawing }
    }

    var selectedAnnotation: CanvasAnnotation? {
        guard let selectedId else { return nil }
        return body.annotations.first { $0.id == selectedId }
    }

    func annotation(_ id: String?) -> CanvasAnnotation? {
        guard let id else { return nil }
        return body.annotations.first { $0.id == id }
    }

    var title: String { canvas.map(CanvasEnvelope.title) ?? String(localized: "canvases.untitled") }
    var entries: [CanvasStack.Entry] { CanvasStack.entries(body) }
    /// Where new marks, layers and groups go: the selected group, or the group holding the selected row.
    var destination: String? {
        guard let selectedId else { return nil }
        if body.groups.contains(where: { $0.id == selectedId }) { return selectedId }
        return CanvasStack.parentGroupId(body, selectedId)
    }

    // MARK: Opening and leaving

    func open() async {
        if let cached = store.canvas(id), CanvasesStore.hasBody(cached) { load(cached) }
        map.onTap = { [weak self] in self?.tapped($0) }
        map.editing = self
        releaseUndo?()
        releaseUndo = HistoryStore.shared.claim(HistoryStore.Scope(undo: { [weak self] in self?.undo() }, redo: { [weak self] in self?.redo() }))
        async let collections: Void = CollectionsStore.shared.refresh()
        async let routes: Void = RoutesStore.shared.refresh()
        do {
            let full = try await store.loadFull(id)
            _ = await (collections, routes)
            guard let full else { return phase = canvas == nil ? .notFound : .ready }
            if full.undecryptable { return phase = .notFound }
            if canvas == nil || body == saved { load(full) }
            phase = .ready
        } catch let error as ApiError where error.statusCode == 404 {
            phase = .notFound
        } catch {
            _ = await (collections, routes)
            if canvas == nil {
                phase = .failed
                banners.error(String(localized: "canvases.loadFailed"))
            } else {
                phase = .ready
            }
        }
    }

    private func load(_ canvas: SavedCanvas) {
        let first = self.canvas == nil
        self.canvas = canvas
        body = CanvasBody(canvas.body)
        saved = body
        versions += 1
        version = versions
        if first { resetHistory() }
        phase = .ready
        publish()
        CanvasMapAppearance.apply(body.mapSettings)
        if first { frameOnOpen() }
    }

    /// Flushes a pending save and hands the map and its settings back.
    func close() {
        if debounce != nil {
            debounce?.cancel()
            debounce = nil
            save()
        }
        drawing.disarm()
        releaseUndo?()
        releaseUndo = nil
        resnaps.values.forEach { $0.cancel() }
        map.editor = nil
        map.onTap = nil
        if map.editing === self { map.editing = nil }
        CanvasMapAppearance.restore()
    }

    private func frameOnOpen() {
        if let camera = body.camera {
            map.map?.fly(to: camera)
        } else if let bounds = CanvasView.contentBounds(body) {
            map.map?.fit(bounds)
        }
    }

    private func publish() {
        var canvas = CanvasRenderPlan.Canvas(id: id, body: body, selectedAnnotationId: selectedId)
        canvas.suppressedAnnotationId = suppressedId
        map.editor = canvas
    }

    // MARK: Editing

    /// Every change goes through here: a new body, drawn at once and saved after the debounce.
    func edit(_ next: CanvasBody) {
        guard next != body else { return }
        body = next
        versions += 1
        version = versions
        publish()
        record()
        scheduleSave()
    }

    private func scheduleSave() {
        status = .saving
        debounce?.cancel()
        debounce = Task { [weak self] in
            try? await Task.sleep(for: Self.saveDebounce)
            guard !Task.isCancelled, let self else { return }
            self.debounce = nil
            self.save()
        }
    }

    private func save() {
        guard saving == nil else { return saveAgain = true }
        guard body != saved else { return status = .saved }
        let sent = body
        saving = Task { [weak self] in
            guard let self else { return }
            let outcome = await self.store.saveBody(self.id, sent.json)
            self.saving = nil
            switch outcome {
            case .saved:
                self.saved = sent
                self.status = self.body == sent ? .saved : .saving
            case .queued:
                self.saved = sent
                self.status = .savedLocally
            case .failed:
                self.status = .saved
                self.banners.error(String(localized: "canvases.saveFailed"))
            }
            if self.saveAgain {
                self.saveAgain = false
                self.save()
            }
        }
    }

    func setVisible(_ id: String, _ visible: Bool) {
        if body.groups.contains(where: { $0.id == id }) {
            edit(body.patchingGroup(id) { $0.visible = visible })
        } else {
            edit(body.patchingLayer(id) { $0.visible = visible })
        }
    }

    func setCollapsed(_ id: String, _ collapsed: Bool) {
        edit(body.patchingGroup(id) { $0.collapsed = collapsed })
    }

    func rename(_ id: String, _ name: String) {
        let name = name.trimmingCharacters(in: .whitespacesAndNewlines)
        if body.groups.contains(where: { $0.id == id }) {
            edit(body.patchingGroup(id) { $0.name = name.isEmpty ? String(localized: "canvases.groups.untitled") : name })
        } else if body.layers.contains(where: { $0.id == id }) {
            edit(body.patchingLayer(id) { $0.name = name.isEmpty ? nil : name })
        } else {
            edit(body.patchingAnnotation(id) { $0.label = name.isEmpty ? nil : name })
        }
    }

    /// Removes a layer or mark; the tool bar's Undo takes it back.
    func remove(_ id: String) {
        let next = body.layers.contains { $0.id == id } ? body.removingLayer(id) : body.removingAnnotation(id)
        if selectedId == id { selectedId = nil }
        if pageMarkId == id { pageMarkId = nil }
        edit(next)
        history.checkpoint()
    }

    func addGroup() {
        let group = CanvasGroup(id: CanvasBody.newId("cg"), name: String(localized: "canvases.groups.untitled"))
        edit(body.adding(group, in: destination))
        selectedId = group.id
    }

    func ungroup(_ id: String) {
        if selectedId == id { selectedId = nil }
        edit(CanvasStack.dissolve(body, id))
    }

    func move(_ id: String, to groupId: String?, index: Int) {
        edit(CanvasStack.move(body, id, to: groupId, index: index))
    }

    /// Moves within one list of siblings, as `List.onMove` reports it.
    func move(in groupId: String?, from source: IndexSet, to destination: Int, siblings: [CanvasStack.Entry]) {
        guard let from = source.first, siblings.indices.contains(from) else { return }
        let id = siblings[from].id
        let index = destination > from ? destination - 1 : destination
        move(id, to: groupId, index: index)
    }

    // MARK: The map

    /// Selects a row from the stack: a mark's page opens while nothing is armed; the map stays where it is.
    func select(_ id: String?) {
        selectedId = id
        inspected = nil
        guard let id, annotation(id) != nil else { return pageMarkId = nil }
        openGroups(holding: id)
        if !drawing.isArmed { pageMarkId = id }
    }

    /// Back from the mark page deselects it.
    func closeMarkPage() {
        pageMarkId = nil
        focusesName = false
        if selectedAnnotation != nil { selectedId = nil }
    }

    func zoom(to id: String) {
        guard let annotation = body.annotations.first(where: { $0.id == id }), let bounds = AnnotationFeatures.bounds(annotation) else { return }
        map.map?.fit(bounds)
    }

    private func openGroups(holding id: String) {
        var next = body
        var child = id
        while let parent = CanvasStack.parentGroupId(next, child) {
            if next.groups.first(where: { $0.id == parent })?.collapsed == true { next = next.patchingGroup(parent) { $0.collapsed = false } }
            child = parent
        }
        edit(next)
    }

    private func tapped(_ tap: CanvasTap) {
        switch tap {
        case .mark(let id):
            if id == selectedId, let mark = annotation(id), mark.tool.isText { return editText(id) }
            selectedId = id
            inspected = nil
            openGroups(holding: id)
            if !drawing.isArmed { pageMarkId = id }
        case .feature(let properties, let point, let kind):
            var feature = CanvasInspection.inspect(properties, yes: String(localized: "canvases.inspect.yes"), no: String(localized: "canvases.inspect.no"))
            if kind == .collection, feature.title == nil { feature.title = String(localized: "canvases.inspect.place") }
            inspected = (feature, point)
        case .nothing:
            if annotation(selectedId) != nil { pageMarkId = nil }
            selectedId = nil
            inspected = nil
        }
    }

    func closeCallout() { inspected = nil }

    func showCallout(_ feature: CanvasInspection.Feature, at point: Coordinates) { inspected = (feature, point) }

    // MARK: Drawing

    /// A finished mark, filed where the user is working; it becomes the selected, fresh row.
    func commit(_ annotation: CanvasAnnotation) {
        edit(body.adding(annotation, in: destination))
        selectedId = annotation.id
        freshId = annotation.id
        freshReset?.cancel()
        freshReset = Task { [weak self] in
            try? await Task.sleep(for: .seconds(1.5))
            guard !Task.isCancelled else { return }
            self?.freshId = nil
        }
        Haptics.play(.selection)
        if !drawing.isArmed { pageMarkId = annotation.id }
    }

    /// Marks the row just added, which the stack scrolls to and highlights for a moment.
    func markFresh(_ id: String) {
        freshId = id
        freshReset?.cancel()
        freshReset = Task { [weak self] in
            try? await Task.sleep(for: .seconds(1.5))
            guard !Task.isCancelled else { return }
            self?.freshId = nil
        }
    }

    func erase(_ id: String) {
        remove(id)
        Haptics.play(.light)
    }

    /// Holds a mark out of the style while the overlay draws it moving; nil puts it back.
    func hold(_ id: String?) {
        guard suppressedId != id else { return }
        suppressedId = id
        publish()
    }

    /// One reshape or move, landed: one patch and one undo step. Routes re-snap and travel-time areas re-fetch.
    func reshape(_ next: CanvasAnnotation, from previous: CanvasAnnotation? = nil) {
        history.checkpoint()
        edit(body.patchingAnnotation(next.id) { $0 = next })
        history.checkpoint()
        suppressedId = nil
        publish()
        let moved = previous.map { $0.positions != next.positions } ?? true
        guard moved else { return }
        if next.tool == .route { resnap(next) }
        if next.tool == .isochrone { refetchIsochrone(next) }
    }

    func removePoint(_ id: String, at index: Int) {
        guard let mark = annotation(id), let next = AnnotationNodes.remove(mark, at: index) else { return }
        reshape(next, from: mark)
        Haptics.play(.light)
    }

    /// `resnap`: the waypoints through the mark's own mode; the old path stays until the new one lands.
    private func resnap(_ mark: CanvasAnnotation) {
        let mode = mark.routedMode ?? drawing.routeMode, waypoints = mark.positions, id = mark.id
        resnaps[id]?.cancel()
        resnaps[id] = Task { [weak self] in
            let path = try? await RouteSnappingService.shared.snap(waypoints, mode: mode)
            guard !Task.isCancelled, let self, let path, self.annotation(id)?.positions == waypoints else { return }
            self.resnaps[id] = nil
            self.edit(self.body.patchingAnnotation(id) { $0.set("routed", path.routed(mode: mode)) })
        }
    }

    /// `refetchIsochrone`: the moved origin with the mark's mode and minutes; the old shape stays until it lands.
    private func refetchIsochrone(_ mark: CanvasAnnotation) {
        guard let origin = mark.positions.first else { return }
        let mode = mark.isochroneMode.flatMap(IsochroneMode.init) ?? .walk, minutes = Int(mark.isochroneMinutes ?? 15), id = mark.id
        let request = IsochroneRequest(origin: Coordinates(lat: origin[1], lng: origin[0]), mode: mode, durations: [minutes * 60], arriveBy: false)
        resnaps[id]?.cancel()
        resnaps[id] = Task { [weak self] in
            let result = try? await IsochroneService.shared.fetchBands(request)
            guard !Task.isCancelled, let self, self.annotation(id)?.positions.first == origin else { return }
            self.resnaps[id] = nil
            guard let geometry = result?.bands.last?.geometry else {
                return self.banners.error(String(localized: result == nil ? "isochrone.errorGeneric" : "isochrone.unreachable"))
            }
            self.edit(self.body.patchingAnnotation(id) {
                $0.set("isochrone", CanvasDrawingStore.isochroneRecord(geometry, mode: mode, minutes: minutes))
            })
        }
    }

    /// Opens a text mark or note's words for typing on the map.
    func editText(_ id: String) {
        guard let mark = annotation(id), mark.tool.isText, let position = mark.positions.first else { return }
        drawing.disarm()
        selectedId = id
        drawing.typing = CanvasDrawingStore.Typing(tool: mark.tool, position: position, annotationId: id, text: mark.label ?? "")
    }

    /// Typing ends: new words commit through the drawing; an existing mark takes its new words, or goes when emptied.
    func finishTyping(_ text: String) {
        guard let typing = drawing.finishTyping(text), let id = typing.annotationId else { return }
        if text.trimmingCharacters(in: .whitespacesAndNewlines).isEmpty {
            remove(id)
        } else if annotation(id)?.label != text {
            edit(body.patchingAnnotation(id) { $0.label = text })
        }
    }

    /// Writes one style field of a mark, from its page.
    func setStyle(_ id: String, _ option: String, _ value: JSONValue?) {
        edit(body.patchingAnnotation(id) { $0.set(option, value) })
    }

    func deleteSelected() {
        guard !drawing.isArmed, drawing.typing == nil, let id = selectedAnnotation?.id else { return }
        remove(id)
    }

    /// Esc and back, in the web's order: the tool, the callout, the mark, and only then the editor.
    func escape() -> Bool {
        if drawing.typing != nil { return false }
        if drawing.isArmed { drawing.disarm(); return true }
        if inspected != nil { inspected = nil; return true }
        if selectedId != nil { closeMarkPage(); selectedId = nil; return true }
        return false
    }

    // MARK: Undo

    private func record() {
        guard !restoring else { return }
        history.record(Snapshot(body: body, version: version, drawing: drawing.snapshot), at: ProcessInfo.processInfo.systemUptime)
        syncUndo()
    }

    private func resetHistory() {
        history.reset(Snapshot(body: body, version: version, drawing: drawing.snapshot))
        syncUndo()
    }

    private func syncUndo() {
        if canUndo != history.canUndo { canUndo = history.canUndo }
        if canRedo != history.canRedo { canRedo = history.canRedo }
    }

    func undo() {
        guard drawing.typing == nil, let snapshot = history.undo() else { return }
        restore(snapshot)
    }

    func redo() {
        guard drawing.typing == nil, let snapshot = history.redo() else { return }
        restore(snapshot)
    }

    private func restore(_ snapshot: Snapshot) {
        restoring = true
        defer { restoring = false }
        drawing.restore(snapshot.drawing)
        if annotation(selectedId) != nil, !snapshot.body.annotations.contains(where: { $0.id == selectedId }) { closeMarkPage() }
        if snapshot.version != version {
            body = snapshot.body
            version = snapshot.version
            publish()
            scheduleSave()
        }
        syncUndo()
    }

    // MARK: Header menu

    var hasStartingView: Bool { body.camera != nil }

    func setStartingView() {
        guard let camera = map.map?.camera else { return }
        edit(body.setting(camera: camera))
        banners.show(String(localized: "canvases.view.saved"))
    }

    func resetStartingView() {
        edit(body.setting(camera: nil))
        banners.show(String(localized: "canvases.view.cleared"))
    }

    var overridesMap: Bool { body.mapSettings != nil }

    func setOverride(_ on: Bool) {
        let settings = on ? CanvasMapAppearance.current() : nil
        edit(body.setting(mapSettings: settings))
        CanvasMapAppearance.apply(settings)
    }

    func setMapSetting(_ key: String, _ value: Bool) {
        guard var settings = body.mapSettings else { return }
        settings[key] = value
        edit(body.setting(mapSettings: settings))
        CanvasMapAppearance.apply(settings)
    }

    func mapSetting(_ key: String) -> Bool {
        body.mapSettings?[key] ?? CanvasMapAppearance.current()[key] ?? false
    }

    /// The file an export wrote, for the share sheet.
    var exported: URL?

    func export(_ format: CanvasGeo.Format) {
        exported = try? CanvasGeo.file(CanvasGeo.collection(body, color: { ThemeColor.hex($0) }), format: format, name: title)
    }

    // MARK: Tapping in the callout

    func callout(at point: Coordinates) -> CGPoint? { map.map?.screenPoint(point) }
}

/// `useCanvasMapSettings`: a canvas's map appearance written into the app's own settings while it's open, the user's
/// values parked on the device so even a crash hands them back on the next launch.
@MainActor
enum CanvasMapAppearance {
    static let keys = ["objects3d", "terrain3d", "hdRoads", "indoorMaps", "poiLabels", "roadLabels", "transitLabels", "placeLabels"]
    private static let parkedKey = "canvas-parked-map-settings"
    private static let paths: [String: ReferenceWritableKeyPath<MapSettingsStore, Bool>] = [
        "objects3d": \.objects3d, "terrain3d": \.terrain3d, "hdRoads": \.hdRoads, "indoorMaps": \.indoorMaps,
        "poiLabels": \.poiLabels, "roadLabels": \.roadLabels, "transitLabels": \.transitLabels, "placeLabels": \.placeLabels,
    ]

    static func current(_ settings: MapSettingsStore = .shared) -> [String: Bool] {
        paths.mapValues { settings[keyPath: $0] }
    }

    static func apply(_ overrides: [String: Bool]?, settings: MapSettingsStore = .shared) {
        guard let overrides else { return restore(settings) }
        if UserDefaults.standard.dictionary(forKey: parkedKey) == nil { UserDefaults.standard.set(current(settings), forKey: parkedKey) }
        for (key, path) in paths { if let value = overrides[key], settings[keyPath: path] != value { settings[keyPath: path] = value } }
    }

    /// Puts the user's own values back, at leaving or at launch after a crash.
    static func restore(_ settings: MapSettingsStore = .shared) {
        guard let parked = UserDefaults.standard.dictionary(forKey: parkedKey) as? [String: Bool] else { return }
        for (key, path) in paths { if let value = parked[key], settings[keyPath: path] != value { settings[keyPath: path] = value } }
        UserDefaults.standard.removeObject(forKey: parkedKey)
    }
}
