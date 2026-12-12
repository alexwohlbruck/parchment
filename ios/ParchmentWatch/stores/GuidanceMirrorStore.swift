import Foundation
import Observation
import os
import ParchmentKit
import WatchKit

/// The phone's guidance, mirrored (31c). The watch never guides: Start, Mute and End are commands to the phone.
@Observable
final class GuidanceMirrorStore {
    static let shared = GuidanceMirrorStore()

    private(set) var state: WatchGuidanceState?
    private(set) var receivedAt = Date.distantPast
    /// The route's steps still ahead, sent by the phone as they change.
    var steps: [WatchRoute.Step] = []
    /// The phone couldn't start guidance on its own.
    var needsPhone = false
    /// The guided route's line, sent by the phone once per route.
    var phoneLine: [Coordinates] = []
    /// Where guidance started from the watch is going, and its line, for the map page.
    private(set) var destination: WatchDestination?
    private(set) var path: [Coordinates] = []

    /// The map page's line: the phone's route, else the one the watch planned when it started the trip.
    var routeLine: [Coordinates] { phoneLine.isEmpty ? path : phoneLine }

    /// Where the map page's pin goes: the watch's destination, else the end of the phone's route.
    var routeDestination: WatchDestination? {
        destination ?? phoneLine.last.map { WatchDestination(name: state?.destination ?? "", coordinates: $0) }
    }

    @ObservationIgnored private var ledger = WatchCueLedger()
    @ObservationIgnored private let log = Logger(subsystem: "app.parchment.watch", category: "cues")

    var isGuiding: Bool { state?.active == true }

    func receive(_ state: WatchGuidanceState) {
        guard state.active else { return clear() }
        self.state = state
        receivedAt = .now
        let haptics = WatchContextStore.shared.context?.settings.haptics ?? true
        let inFront = WKApplication.shared().applicationState == .active
        if let haptic = ledger.haptic(for: state, now: .now, enabled: haptics && inFront) {
            log.debug("cue \(state.cue?.id ?? "", privacy: .public): \(haptic.rawValue, privacy: .public)")
            WatchDevice.play(haptic)
        }
    }

    func clear() {
        state = nil
        steps = []
        phoneLine = []
        destination = nil
        path = []
    }

    func setMuted(_ muted: Bool) async {
        guard let state else { return }
        self.state?.muted = muted
        if await PhoneLink.shared.send(.setMuted(muted)) != .ok { self.state?.muted = state.muted }
    }

    func end() async {
        clear()
        _ = await PhoneLink.shared.send(.endGuidance)
    }

    /// Start (31b): the phone plans and guides; the guidance screen shows once its first state arrives.
    func start(_ destination: WatchDestination, mode: String, path: [Coordinates]) async -> Bool {
        needsPhone = false
        switch await PhoneLink.shared.send(.startGuidance(destination: destination, mode: mode)) {
        case .ok?:
            self.destination = destination
            self.path = path
            return true
        case .error(.needsPhone)?:
            needsPhone = true
            return false
        default: return false
        }
    }

    #if DEBUG
    func useFixture(_ name: String) {
        guard var state = WatchFixture.guidance(name) else { return }
        if name != "guidance-stale" { state.sentAt = .now }
        self.state = state
        receivedAt = state.sentAt
        steps = WatchFixture.guidanceSteps
        let work = WatchDestination(name: state.destination, coordinates: WatchFixture.work)
        destination = work
        path = WatchFixture.route(to: work, mode: state.mode).path
    }
    #endif
}
