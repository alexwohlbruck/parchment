import CoreGraphics
import Foundation
import Observation
import ParchmentKit

/// One map's camera and its motion (31i): drags move it in the same frame, flings coast, the Crown zooms, Recentre follows.
@Observable
final class MapCameraModel {
    static let followZoom = 16.0
    /// Recentre zooms in to `followZoom` from further out than this.
    static let recentreFloor = 13.0
    /// `sensitivity: .low` gives about 13 Crown units a turn on watchOS 26; this makes a turn about 3 levels.
    static let crownZoom = CrownZoom(levelsPerUnit: 0.225)

    private(set) var camera: MapCamera
    private(set) var animation: MapAnimation?
    private(set) var following: Bool
    /// The Digital Crown's value; kept in step with the zoom.
    var crown: Double
    private(set) var isZooming = false
    private(set) var isDragging = false

    @ObservationIgnored var viewport: CGSize = .zero
    @ObservationIgnored let crownZoom = MapCameraModel.crownZoom
    @ObservationIgnored private var dragStart: MapCamera?
    @ObservationIgnored private var animationEnd: Task<Void, Never>?
    @ObservationIgnored private var idle: Task<Void, Never>?
    /// Where the Crown zooms about while following: the dot.
    @ObservationIgnored var followAnchor: Coordinates?

    init(camera: MapCamera, following: Bool) {
        self.camera = camera
        self.following = following
        crown = Self.crownZoom.crown(for: camera.zoom)
    }

    var isMoving: Bool { animation != nil || isDragging || isZooming }

    /// The camera to draw at `date`.
    func camera(at date: Date) -> MapCamera {
        animation?.camera(at: date) ?? camera
    }

    // MARK: Input

    func dragChanged(_ translation: CGSize) {
        if dragStart == nil {
            settleAnimation(at: .now)
            dragStart = camera
            isDragging = true
            following = false
        }
        camera = dragStart!.panned(by: CGVector(dx: translation.width, dy: translation.height))
    }

    func dragEnded(_ velocity: CGSize, reduceMotion: Bool) {
        dragStart = nil
        isDragging = false
        guard !reduceMotion else { return }
        let inertia = MapInertia(velocity: CGVector(dx: velocity.width, dy: velocity.height))
        guard inertia.duration > 0 else { return }
        animate(.coast(inertia))
    }

    /// The Crown turned. Values it sets itself (to stay in step) change nothing.
    func crownChanged(_ value: Double) {
        let zoom = crownZoom.zoom(for: value)
        guard abs(zoom - camera.zoom) > 1e-6 else { return }
        settleAnimation(at: .now)
        isZooming = true
        camera = camera.zoomed(to: zoom, about: anchor, in: viewport)
        settleZoom()
    }

    /// Once the Crown has been still for 150 ms the zoom counts as settled and its level may load.
    private func settleZoom() {
        idle?.cancel()
        idle = Task {
            try? await Task.sleep(for: .milliseconds(150))
            guard !Task.isCancelled else { return }
            isZooming = false
            #if DEBUG
            if MapFrameStats.enabled { MapFrameStats.note("zoom settled \(camera.zoom)") }
            #endif
        }
    }

    func doubleTap(at point: CGPoint, reduceMotion: Bool) {
        settleAnimation(at: .now)
        following = false
        let zoom = crownZoom.zoomIn(from: camera.zoom)
        if reduceMotion {
            setCamera(camera.zoomed(to: zoom, about: point, in: viewport))
        } else {
            animate(.zoom(to: zoom, anchor: point))
        }
    }

    func zoom(by levels: Double) {
        settleAnimation(at: .now)
        let zoom = levels > 0 ? crownZoom.zoomIn(from: camera.zoom) : crownZoom.zoomOut(from: camera.zoom)
        setCamera(camera.zoomed(to: zoom, about: anchor, in: viewport))
    }

    func recentre(on here: Coordinates, reduceMotion: Bool) {
        settleAnimation(at: .now)
        following = true
        let zoom = camera.zoom < Self.recentreFloor ? Self.followZoom : camera.zoom
        let target = MapCamera(center: here, zoom: zoom)
        if reduceMotion { setCamera(target) } else { animate(.move(to: target)) }
    }

    /// A new fix while following keeps the dot centred.
    func follow(_ here: Coordinates) {
        followAnchor = here
        guard following, animation == nil, !isDragging else { return }
        camera = MapCamera(center: here, zoom: camera.zoom)
    }

    /// Where the camera will rest when the current motion ends.
    var restingCamera: MapCamera {
        guard let animation else { return camera }
        return animation.camera(at: animation.start.addingTimeInterval(animation.duration))
    }

    // MARK: Motion

    private var anchor: CGPoint {
        if following, let followAnchor { return camera.point(for: followAnchor, in: viewport) }
        return CGPoint(x: viewport.width / 2, y: viewport.height / 2)
    }

    private func animate(_ kind: MapAnimation.Kind) {
        let animation = MapAnimation(from: camera, kind: kind, start: .now, viewport: viewport)
        self.animation = animation
        animationEnd?.cancel()
        animationEnd = Task {
            try? await Task.sleep(for: .seconds(animation.duration))
            guard !Task.isCancelled, self.animation == animation else { return }
            settleAnimation(at: animation.start.addingTimeInterval(animation.duration))
        }
    }

    /// Stops any motion where it is now, so a touch during a coast stops it at once.
    private func settleAnimation(at date: Date) {
        guard let animation else { return }
        animationEnd?.cancel()
        self.animation = nil
        setCamera(animation.camera(at: min(date, animation.start.addingTimeInterval(animation.duration))))
    }

    private func setCamera(_ camera: MapCamera) {
        self.camera = camera
        crown = crownZoom.crown(for: camera.zoom)
    }
}
