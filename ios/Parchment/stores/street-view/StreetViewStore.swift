import Foundation
import ImageIO
import Observation
import ParchmentKit

/// What street view asks of the map: move to an image, and draw the view cone.
protocol StreetViewMap: AnyObject {
    func flyStreetView(to point: Coordinates)
    func jumpStreetView(to point: Coordinates, opening: Bool)
    func showPegman(_ pegman: Pegman?)
}

/// Street view's state, as `StreetView.vue` and `Map.vue` hold it: the image shown, its sequence and neighbours, where
/// the view looks, which view is large, and whether street view turned the coverage on.
@Observable
final class StreetViewStore {
    static var shared: StreetViewStore { WindowRegistry.shared.active.streetView }

    enum Phase: Equatable { case loading, shown, unavailable, offline }

    private(set) var phase = Phase.loading
    private(set) var image: StreetImage?
    private(set) var panorama: PanoramaImage?
    private(set) var sequence: [String] = []
    private(set) var isBusy = false
    /// Where the view looks, written every frame of a drag, so it isn't observed: the panorama follows `aim` instead.
    @ObservationIgnored private(set) var angles = PanoramaAngles(heading: 0, pitch: 0, zoom: 0) {
        didSet {
            guard angles != oldValue else { return }
            updatePegman()
            let point = Cardinal(bearing: angles.heading)
            if point != facing { facing = point }
            heading = angles.heading
            if angles.zoom > 1 { loadOriginal() }
        }
    }
    /// Bumped when the store turns the view itself, rather than the panorama reporting a look.
    private(set) var aim = 0
    /// The eight-point heading the view faces, for VoiceOver.
    private(set) var facing = Cardinal.north
    /// The world heading, for the compass dial alone.
    private(set) var heading = 0.0
    /// The large view's horizontal field of view, for the cone.
    var fieldOfView = 60.0 {
        didSet { if fieldOfView != oldValue { updatePegman() } }
    }
    /// The map is large and the imagery in the inset.
    var mapLarge = false
    /// The peek street view grew from, which Close shrinks it back into.
    private(set) var peekOrigin: StreetPeekOrigin?
    /// The imagery sits in the peek's frame: before it grows, and after it shrinks back on Close.
    var atPeek = false
    /// Close is shrinking the imagery back into the peek.
    private(set) var closingToPeek = false
    /// The imagery just shrank into the peek, so the peek takes its place without a transition.
    @ObservationIgnored var returnedToPeek = false
    private(set) var neighbours: [StreetNeighbour] = []

    @ObservationIgnored weak var map: StreetViewMap?
    @ObservationIgnored private var target: Coordinates?
    /// Kept on the device, so coverage street view turned on still goes off after the app is quit with it open.
    @ObservationIgnored private var autoEnabled: Bool {
        get { defaults.bool(forKey: Self.autoEnabledKey) }
        set { defaults.set(newValue, forKey: Self.autoEnabledKey) }
    }
    @ObservationIgnored private let defaults: UserDefaults
    @ObservationIgnored private var loadedId: String?
    @ObservationIgnored private var originalTask: Task<Void, Never>?
    @ObservationIgnored private let service: MapillaryService
    @ObservationIgnored private let router: Router
    @ObservationIgnored private let layers: LayersStore

    init(service: MapillaryService = .shared, router: Router, layers: LayersStore = .shared, defaults: UserDefaults = .standard) {
        self.service = service
        self.router = router
        self.layers = layers
        self.defaults = defaults
        if autoEnabled { Task { await turnOffLeftoverCoverage() } }
    }

    /// Street view was open when the app last quit: once the coverage layers load, put them back off.
    private func turnOffLeftoverCoverage() async {
        for _ in 0..<120 where !Self.hasCoverage(layers) { try? await Task.sleep(for: .milliseconds(500)) }
        guard autoEnabled, !isOpen, Self.hasCoverage(layers) else { return }
        autoEnabled = false
        layers.setGroupVisible(Self.groupId, false)
    }

    var isOpen: Bool {
        if case .street = router.route { true } else { false }
    }

    /// The image the route names, while street view is open.
    var routeImageId: String? {
        if case .street(let id) = router.route { id } else { nil }
    }

    var pegman: Pegman? {
        guard isOpen, let position = image?.position else { return nil }
        return Pegman(position: position, bearing: angles.heading, fov: fieldOfView)
    }

    /// The panorama looked somewhere.
    func looked(_ next: PanoramaAngles) {
        angles = next
    }

    /// Turns the view from outside the panorama: the first facing, a photo's own heading, VoiceOver.
    func turn(to next: PanoramaAngles) {
        angles = next
        aim += 1
    }

    var sequenceIndex: Int? { image.flatMap { image in sequence.firstIndex(of: image.id) } }
    var canStepBack: Bool { (sequenceIndex ?? 0) > 0 }
    var canStepForward: Bool { sequenceIndex.map { $0 < sequence.count - 1 } ?? false }

    // MARK: Opening and closing

    /// `click:mapillary-image`: the map flies to the image, the route opens on it (replacing street view's own), and
    /// the coverage comes on if nothing showed it.
    func open(_ request: StreetViewRequest, from peek: StreetPeekOrigin? = nil) {
        if let position = request.position { map?.flyStreetView(to: position) }
        if !isOpen {
            returnedToPeek = false
            target = request.target
            peekOrigin = peek
            atPeek = peek != nil
        }
        router.push(.street(id: request.imageId))
    }

    /// Street view came up, by any way in: the imagery large, and the coverage on if nothing showed it.
    func entered() {
        mapLarge = false
        if StreetViewRules.autoEnables(coverageVisible: Self.coverageVisible(layers)) {
            autoEnabled = true
            layers.setGroupVisible(Self.groupId, true)
        }
    }

    /// Close: back to whatever opened street view. From the peek, the imagery first shrinks back into it, and
    /// `finishClose` leaves.
    func close() {
        guard peekOrigin != nil, !mapLarge else { return router.back() }
        closingToPeek = true
    }

    /// The imagery is back in the peek's frame.
    func finishClose() {
        returnedToPeek = true
        router.back()
    }

    /// Street view went away, by Close or any other route change: the coverage goes off again if street view turned
    /// it on.
    func left() {
        originalTask?.cancel()
        originalTask = nil
        if autoEnabled {
            autoEnabled = false
            layers.setGroupVisible(Self.groupId, false)
        }
        image = nil
        panorama = nil
        sequence = []
        neighbours = []
        loadedId = nil
        target = nil
        peekOrigin = nil
        atPeek = false
        closingToPeek = false
        phase = .loading
        map?.showPegman(nil)
    }

    // MARK: Loading

    /// Loads the route's image: the first one faces its target or its own heading; later ones keep the view's heading
    /// and zoom, and a photo centres on its own. A failure after the first keeps the image shown.
    func load(_ id: String) async {
        guard id != loadedId else { return }
        let first = image == nil
        loadedId = id
        originalTask?.cancel()
        originalTask = nil
        isBusy = true
        defer { if loadedId == id { isBusy = false } }
        if first { phase = .loading }
        do {
            let next = try await service.image(id)
            guard loadedId == id else { return }
            let tier1 = next.thumb1024 ?? next.thumb2048
            guard let url = tier1, let decoded = await Self.decode(try await service.bytes(url)) else { throw MapillaryService.Failure.unavailable }
            guard loadedId == id else { return }
            let pano = PanoramaCameraType(raw: next.cameraType) == .spherical
            let own = next.heading ?? 0
            if first {
                turn(to: PanoramaAngles(heading: StreetViewRules.firstHeading(position: next.position, target: target, isPano: pano, imageHeading: own),
                                        pitch: 0, zoom: 0))
            } else if !pano {
                turn(to: PanoramaAngles(heading: own, pitch: 0, zoom: angles.zoom))
            }
            image = next
            panorama = PanoramaImage(id: id, tier: 1, image: decoded, camera: Self.camera(next))
            phase = .shown
            if let position = next.position { map?.jumpStreetView(to: position, opening: first) }
            updatePegman()
            await loadSurroundings(next)
            if let url = next.thumb2048, url != tier1, let sharper = await Self.decode(try await service.bytes(url)), loadedId == id {
                panorama = PanoramaImage(id: id, tier: 2, image: sharper, camera: Self.camera(next))
            }
            if angles.zoom > 1 { loadOriginal() }
        } catch {
            guard loadedId == id, first else { return }
            phase = (error as? MapillaryService.Failure) == .offline ? .offline : .unavailable
        }
    }

    struct LoadKey: Equatable {
        var imageId: String?
        var token: String?
    }

    /// The server's Mapillary token, which arrives with the configured integrations.
    var token: String? { layers.integrationConfigValue("mapillary", "accessToken") }

    /// Loads the route's image once the token is known; a server without Mapillary shows Unavailable.
    func loadRouteImage() async {
        guard let id = routeImageId else { return }
        guard token != nil else {
            if layers.sources != nil, !Self.hasCoverage(layers) { phase = .unavailable }
            return
        }
        await load(id)
    }

    /// Tries the route's image again, after a failure.
    func retry() async {
        guard let id = routeImageId else { return }
        loadedId = nil
        await load(id)
    }

    private func loadOriginal() {
        guard originalTask == nil, (panorama?.tier ?? 0) < 3, let image, let url = image.thumbOriginal else { return }
        originalTask = Task { [weak self] in
            guard let data = try? await self?.service.bytes(url), let decoded = await Self.decode(data, maxPixels: Self.maxTextureWidth),
                  let self, !Task.isCancelled, self.image?.id == image.id else { return }
            self.panorama = PanoramaImage(id: image.id, tier: 3, image: decoded, camera: Self.camera(image))
        }
    }

    private func loadSurroundings(_ image: StreetImage) async {
        let service = service
        async let sequence: [String]? = if let id = image.sequence { try? await service.sequence(id) } else { nil }
        async let nearby: [StreetNeighbour]? = if let point = image.position { try? await service.neighbours(around: point) } else { nil }
        let (ids, spatial) = await (sequence, nearby)
        guard self.image?.id == image.id else { return }
        if let ids { self.sequence = ids }
        neighbours = spatial ?? []
    }

    // MARK: Moving

    func step(_ offset: Int) {
        guard let index = sequenceIndex, sequence.indices.contains(index + offset) else { return }
        move(to: sequence[index + offset])
    }

    /// Tap to move: towards the tap, on the ground, to the nearest image in that direction.
    func tapped(heading: Double, pitch: Double) {
        guard let image, let position = image.position else { return }
        if let id = StreetViewRules.move(from: position, tapHeading: heading, tapPitch: pitch, candidates: candidates, current: image.id) {
            move(to: id)
        }
    }

    /// Moves towards one of the eight compass points, for VoiceOver.
    func move(towards point: Cardinal) {
        guard let image, let position = image.position, let index = Cardinal.allCases.firstIndex(of: point) else { return }
        if let id = StreetViewRules.move(from: position, tapHeading: Double(index) * 45, tapPitch: StreetViewRules.groundPitch, candidates: candidates, current: image.id) {
            move(to: id)
        }
    }

    var moveSectors: [Cardinal] {
        guard let image, let position = image.position else { return [] }
        return StreetViewRules.moveSectors(from: position, candidates: candidates, current: image.id)
    }

    /// The sequence neighbours (where their positions are known) and the spatial ones.
    private var candidates: [StreetNeighbour] {
        let byId = Dictionary(neighbours.map { ($0.id, $0) }, uniquingKeysWith: { first, _ in first })
        guard let index = sequenceIndex else { return neighbours }
        let adjacent = [index - 1, index + 1].filter(sequence.indices.contains).compactMap { byId[sequence[$0]] }
        return neighbours + adjacent
    }

    private func move(to id: String) {
        router.push(.street(id: id))
    }

    private func updatePegman() {
        map?.showPegman(pegman)
    }

    // MARK: Helpers

    static let groupId = "default:group:mapillary"
    private static let autoEnabledKey = "street-view-auto-coverage"
    /// The original is downsampled to this width at decode, within every supported GPU's texture limit.
    private static let maxTextureWidth = 8192
    static let layerType = "street-view"

    static func coverageVisible(_ layers: LayersStore) -> Bool {
        layers.library.layers.contains { $0.type == layerType && $0.visible }
    }

    static func hasCoverage(_ layers: LayersStore) -> Bool {
        layers.library.layers.contains { $0.type == layerType }
    }

    private static func camera(_ image: StreetImage) -> PanoramaCameraModel {
        PanoramaCameraModel.mapillary(cameraType: image.cameraType, parameters: image.cameraParameters, width: image.width, height: image.height,
                                      rotation: image.computedRotation, compass: image.heading)
    }

    /// Decodes off the main actor, downsampled to `maxPixels` wide when given.
    private static func decode(_ data: Data, maxPixels: Int? = nil) async -> CGImage? {
        await Task.detached(priority: .userInitiated) {
            guard let source = CGImageSourceCreateWithData(data as CFData, nil) else { return nil }
            guard let maxPixels else { return CGImageSourceCreateImageAtIndex(source, 0, nil) }
            let options: [CFString: Any] = [kCGImageSourceCreateThumbnailFromImageAlways: true, kCGImageSourceThumbnailMaxPixelSize: maxPixels,
                                            kCGImageSourceCreateThumbnailWithTransform: false]
            return CGImageSourceCreateThumbnailAtIndex(source, 0, options as CFDictionary)
        }.value
    }
}
