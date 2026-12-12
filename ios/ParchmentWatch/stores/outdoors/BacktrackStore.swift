import CoreLocation
import Foundation
import Observation
import ParchmentKit

/// Backtrack (31n): records the path walked through 31k's background location session and guides back along it on
/// the watch alone, with no network. The path never leaves the watch.
@Observable
final class BacktrackStore {
    static let shared = BacktrackStore()

    private(set) var path: BacktrackPath?
    /// The id guidance runs a retrace under, so its trip page knows.
    static let retraceId = "backtrack"

    var isRecording: Bool { path?.isRecording == true }
    var canRetrace: Bool { path?.canRetrace == true }
    var line: [Coordinates] { path?.line ?? [] }

    @ObservationIgnored private let location = GuideLocation()
    private static let file = "backtrack.json"

    init() {
        path = WatchFiles.read(BacktrackPath.self, from: Self.file)
        location.onLocation = { [weak self] in self?.receive($0) }
        expire()
        if isRecording { resume() }
    }

    func start() {
        path = BacktrackPath(startedAt: Date.now.timeIntervalSince1970)
        save()
        resume()
    }

    func stop() {
        guard isRecording else { return }
        location.stop()
        path?.stoppedAt = Date.now.timeIntervalSince1970
        save()
    }

    /// Stops recording and guides back to where it started.
    func retrace() {
        stop()
        guard let path, path.canRetrace else { return }
        let segment = Backtrack.segment(path.retrace, id: Self.retraceId) { t("guidance.voice.maneuvers.\($0)") }
        WatchGuide.shared.start(.init(segments: [segment], destination: t("watch.backtrack.title"), planId: nil, startedAt: .now,
                                      retrace: true, profile: path.retraceProfile))
        WatchRouter.shared.showGuidance()
    }

    /// Recording starts by itself when the watch guides a walk on the Outdoors map.
    func guidanceStarted(mode: String, retrace: Bool) {
        guard !retrace, !isRecording, TravelMode.canonical(mode) == "walking", OutdoorsStore.shared.style == .outdoors else { return }
        start()
    }

    func expire(now: Date = .now) {
        guard let path, path.isExpired(now: now.timeIntervalSince1970) else { return }
        wipe()
    }

    func wipe() {
        location.stop()
        path = nil
        WatchFiles.remove(Self.file)
    }

    #if DEBUG
    /// A stopped recording of `line`, a fix every 6 s, for screenshots where the simulator can't walk.
    func useFixture(_ line: [Coordinates]) {
        let start = Date.now.timeIntervalSince1970 - Double(line.count) * 6
        var recorded = BacktrackPath(startedAt: start)
        recorded.fixes = line.enumerated().map { BacktrackFix(lat: $1.lat, lng: $1.lng, altitude: 214 + Double($0), t: start + Double($0) * 6) }
        recorded.stoppedAt = Date.now.timeIntervalSince1970
        path = recorded
        save()
    }
    #endif

    private func resume() {
        location.start(mode: "walking")
        location.setInterval(ms: Int(BacktrackPath.interval * 1000), speed: 0)
    }

    private func receive(_ reading: CLLocation) {
        let fix = BacktrackFix(lat: reading.coordinate.latitude, lng: reading.coordinate.longitude,
                               altitude: reading.verticalAccuracy >= 0 ? reading.altitude : nil, t: reading.timestamp.timeIntervalSince1970)
        guard path?.record(fix, accuracy: reading.horizontalAccuracy) == true else { return }
        save()
    }

    private func save() {
        if let path { WatchFiles.write(path, to: Self.file) }
    }
}
