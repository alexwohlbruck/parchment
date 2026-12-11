import Foundation
import Observation
import ParchmentKit

/// The Travel time tool's inputs and the bands they reach (`isochrone.store.ts`). A control change supersedes the
/// request before it, so a slider drag is one request.
@Observable
final class IsochroneStore {
    static var shared: IsochroneStore { WindowRegistry.shared.active.isochrone }

    enum Status: Equatable { case empty, loading, ready, error }
    enum Failure: Equatable { case unreachable, generic }

    private(set) var origin: Coordinates?
    private(set) var mode: IsochroneMode = .walk
    /// Reach of the outermost contour.
    private(set) var maxMinutes = 15
    private(set) var bandCount = 3
    /// The area that can reach the origin, rather than be reached from it.
    private(set) var arriveBy = false

    private(set) var bands: [IsochroneBand] = []
    private(set) var meta: IsochroneResponse.Meta?
    private(set) var status: Status = .empty
    private(set) var failure: Failure?

    var durations: [Int] { Isochrone.durations(maxMinutes: maxMinutes, bands: bandCount) }

    @ObservationIgnored private let fetch: (IsochroneRequest) async throws -> IsochroneResult
    @ObservationIgnored private let debounce: Duration
    @ObservationIgnored private var requestId = 0
    @ObservationIgnored private var task: Task<Void, Never>?

    init(debounce: Duration = .milliseconds(350),
         fetch: @escaping (IsochroneRequest) async throws -> IsochroneResult = { try await IsochroneService.shared.fetchBands($0) }) {
        self.debounce = debounce
        self.fetch = fetch
    }

    func setOrigin(_ next: Coordinates?) {
        origin = next
        guard next != nil else { return reset() }
        request()
    }

    func setMode(_ next: IsochroneMode) {
        mode = next
        maxMinutes = min(maxMinutes, Isochrone.maxMinutes(for: next))
        scheduleRequest()
    }

    func setMaxMinutes(_ next: Int) {
        guard next != maxMinutes else { return }
        maxMinutes = min(next, Isochrone.maxMinutes(for: mode))
        scheduleRequest()
    }

    func setBandCount(_ next: Int) {
        bandCount = next
        scheduleRequest()
    }

    func setArriveBy(_ next: Bool) {
        arriveBy = next
        scheduleRequest()
    }

    func retry() {
        if origin != nil { request() }
    }

    /// Everything but the inputs, which last for the session.
    func clear() {
        origin = nil
        reset()
    }

    private func reset() {
        task?.cancel()
        task = nil
        requestId += 1
        bands = []
        meta = nil
        status = .empty
        failure = nil
    }

    /// The bands on screen no longer match the controls, so it says so before the debounce elapses.
    private func scheduleRequest() {
        guard origin != nil else { return }
        status = .loading
        failure = nil
        start(after: debounce)
    }

    private func request() {
        guard origin != nil else { return }
        status = .loading
        failure = nil
        start(after: nil)
    }

    private func start(after delay: Duration?) {
        task?.cancel()
        requestId += 1
        let id = requestId
        task = Task { [weak self] in
            if let delay { try? await Task.sleep(for: delay) }
            guard !Task.isCancelled, let self, let origin = self.origin else { return }
            let request = IsochroneRequest(origin: origin, mode: mode, durations: durations, arriveBy: arriveBy)
            do {
                let result = try await fetch(request)
                guard id == requestId, !Task.isCancelled else { return }
                bands = result.bands
                meta = result.meta
                status = result.bands.isEmpty ? .error : .ready
                failure = result.bands.isEmpty ? .unreachable : nil
            } catch {
                guard id == requestId, !Task.isCancelled else { return }
                bands = []
                meta = nil
                status = .error
                failure = .generic
            }
            if id == requestId { task = nil }
        }
    }
}
