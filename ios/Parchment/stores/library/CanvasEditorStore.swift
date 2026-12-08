import CoreGraphics
import Foundation
import Observation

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
    var selectedId: String? { didSet { publish() } }
    /// A tapped feature's callout.
    private(set) var inspected: (feature: CanvasInspection.Feature, at: Coordinates)?

    @ObservationIgnored private var saved = CanvasBody.empty
    @ObservationIgnored private var saving: Task<Void, Never>?
    @ObservationIgnored private var saveAgain = false
    @ObservationIgnored private var debounce: Task<Void, Never>?
    @ObservationIgnored private let store: CanvasesStore
    @ObservationIgnored private let map: CanvasMapStore
    @ObservationIgnored private let banners: BannerStore

    static let saveDebounce: Duration = .milliseconds(900)

    init(id: String, store: CanvasesStore = .shared, map: CanvasMapStore = .shared, banners: BannerStore = .shared) {
        self.id = id
        self.store = store
        self.map = map
        self.banners = banners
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
        map.editor = nil
        map.onTap = nil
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
        map.editor = CanvasRenderPlan.Canvas(id: id, body: body, selectedAnnotationId: selectedId)
    }

    // MARK: Editing

    /// Every change goes through here: a new body, drawn at once and saved after the debounce.
    func edit(_ next: CanvasBody) {
        guard next != body else { return }
        body = next
        publish()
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

    /// Removes a layer or mark, with Undo on a banner until the tool bar's Undo exists.
    func remove(_ id: String) {
        let before = body
        let next = body.layers.contains { $0.id == id } ? body.removingLayer(id) : body.removingAnnotation(id)
        if selectedId == id { selectedId = nil }
        edit(next)
        HistoryStore.shared.record(HistoryStore.Entry(label: String(localized: "canvases.layers.remove"), undoneLabel: nil,
                                                      undo: { [weak self] in self?.edit(before) },
                                                      redo: { [weak self] in self?.edit(next) }))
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

    func select(_ id: String?) {
        selectedId = id
        inspected = nil
        guard let id, let annotation = body.annotations.first(where: { $0.id == id }) else { return }
        openGroups(holding: id)
        if let bounds = AnnotationFeatures.bounds(annotation) { map.map?.fit(bounds) }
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
            selectedId = id
            inspected = nil
            openGroups(holding: id)
        case .feature(let properties, let point, let kind):
            var feature = CanvasInspection.inspect(properties, yes: String(localized: "canvases.inspect.yes"), no: String(localized: "canvases.inspect.no"))
            if kind == .collection, feature.title == nil { feature.title = String(localized: "canvases.inspect.place") }
            inspected = (feature, point)
        case .nothing:
            selectedId = nil
            inspected = nil
        }
    }

    func closeCallout() { inspected = nil }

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
