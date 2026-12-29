import Foundation
import Observation
import ParchmentKit

/// Faster routes mid-trip (`useAlternativeRoutes.ts`): every couple of minutes on a long stretch, asks for other ways to
/// the segment's end and offers the best for 10 s. A dismissal or a timeout holds offers off for 10 min.
@Observable
final class AlternativeRoutesStore {
    static let shared = AlternativeRoutesStore()

    struct Offer: Equatable {
        var segmentIndex: Int
        var segment: [String: JSONValue]
        var geometry: [Coordinates]
        var reason: OfferReason
        var saved: Double
        var via: String?
        var countdown: OfferCountdown
    }

    private(set) var offer: Offer?

    static let offerSeconds = 10.0
    private static let dismissedFor: TimeInterval = 10 * 60

    @ObservationIgnored private let guidance: GuidanceStore
    @ObservationIgnored private let reroutes: RerouteService
    @ObservationIgnored private var checker: Task<Void, Never>?
    @ObservationIgnored private var expiry: Task<Void, Never>?
    @ObservationIgnored private var dismissedUntil = Date.distantPast
    @ObservationIgnored private var foreground = true

    init(guidance: GuidanceStore = .shared, reroutes: RerouteService = .shared) {
        self.guidance = guidance
        self.reroutes = reroutes
    }

    func start() {
        guard checker == nil else { return }
        checker = Task { [weak self] in
            while !Task.isCancelled {
                try? await Task.sleep(for: .seconds(Alternatives.checkIntervalSec))
                await self?.check()
            }
        }
    }

    func stop() {
        checker?.cancel()
        checker = nil
        candidates = []
        previewed = nil
        clearOffer()
    }

    typealias Candidate = AlternativeCandidate<[String: JSONValue]>

    /// The stretch being guided: its segment, where it ends, and the seconds left on it.
    struct Stretch {
        var startedAt: Date
        var index: Int
        var segment: TimelineSegment
        var end: Coordinates
        var remaining: Double
    }

    /// The ways to the segment's end last asked for, for the Routes panel.
    private(set) var candidates: [Candidate] = []
    private(set) var isLoading = false
    /// A candidate's line shown while it's pressed in the Routes panel.
    private(set) var previewed: [Coordinates]?

    var stretch: Stretch? {
        guard guidance.hasRoutingPosition, let session = guidance.session, let puck = guidance.puck, let span = session.route.segment(at: puck.s),
              session.segments.indices.contains(span.index), let end = session.segments[span.index].geometry.last
        else { return nil }
        let segment = session.segments[span.index]
        guard Reroute.canReroute(segment.mode) else { return nil }
        let fraction = span.endDistance > span.startDistance ? (span.endDistance - puck.s) / (span.endDistance - span.startDistance) : 0
        return Stretch(startedAt: session.startedAt, index: span.index, segment: segment, end: end, remaining: segment.duration * max(0, fraction))
    }

    /// Asks for the ways to the segment's end from here.
    @discardableResult
    func fetchCandidates() async -> Stretch? {
        guard let here = stretch, let puck = guidance.puck, let route = guidance.session?.route else { return nil }
        isLoading = true
        defer { isLoading = false }
        let origin = Reroute.puckOrigin(puck)
        guard let routes = try? await reroutes.alternatives(position: origin.position, heading: origin.heading, speed: puck.speed,
                                                            destination: here.end, mode: here.segment.mode,
                                                            preferences: guidance.routingPreferences(for: here.segment.mode)),
              let now = stretch, now.startedAt == here.startedAt, now.index == here.index
        else { return nil }
        candidates = routes.compactMap { alternative -> Candidate? in
            guard let metrics = alternative["metrics"]?.decode(RouteMetrics.self) else { return nil }
            return Candidate(route: alternative, metrics: metrics,
                             overlap: Alternatives.overlapShare(Self.geometry(alternative), route: route, from: puck.s))
        }
        return here
    }

    /// Asks now, if the stretch ahead is long enough and no turn is near; `force` skips that test, for debug launches.
    func check(force: Bool = false) async {
        guard offer == nil, Date.now >= dismissedUntil, guidance.status == .navigating, let here = stretch, let puck = guidance.puck,
              let summary = guidance.summary
        else { return }
        let toManeuver = summary.distanceToNext.map { puck.speed > 0.5 ? $0 / puck.speed : .infinity } ?? .infinity
        guard force || Alternatives.shouldCheck(remainingSec: here.remaining, toManeuverSec: toManeuver),
              await fetchCandidates() != nil, offer == nil,
              let best = Alternatives.chooseOffer(candidates, mode: here.segment.mode, remainingSec: here.remaining)
        else { return }
        show(Offer(segmentIndex: here.index, segment: best.route, geometry: Self.geometry(best.route), reason: best.reason,
                   saved: best.saved, via: best.via, countdown: OfferCountdown(duration: Self.offerSeconds, paused: !foreground)))
    }

    /// Follows a candidate picked in the Routes panel.
    func take(_ candidate: Candidate) {
        guard let index = stretch?.index else { return }
        preview(nil)
        clearOffer()
        guidance.takeAlternative(candidate.route, at: index)
    }

    func preview(_ candidate: Candidate?) {
        previewed = candidate.map { Self.geometry($0.route) }
    }

    func accept() {
        guard let offer else { return }
        clearOffer()
        guidance.takeAlternative(offer.segment, at: offer.segmentIndex)
    }

    func dismiss() {
        dismissedUntil = .now.addingTimeInterval(Self.dismissedFor)
        clearOffer()
    }

    /// Holds an offer's countdown while the app is away and resumes it on return, if the offer still applies.
    func setForeground(_ isForeground: Bool) {
        guard isForeground != foreground else { return }
        foreground = isForeground
        guard var offer else { return }
        expiry?.cancel()
        expiry = nil
        if !isForeground {
            offer.countdown.pause()
            self.offer = offer
            return
        }
        guard guidance.status == .navigating, guidance.session?.route.segment(at: guidance.puck?.s ?? 0)?.index == offer.segmentIndex else {
            return clearOffer()
        }
        offer.countdown.resume()
        self.offer = offer
        scheduleExpiry()
    }

    private func show(_ offer: Offer) {
        self.offer = offer
        if foreground { scheduleExpiry() }
    }

    private func scheduleExpiry() {
        guard let left = offer?.countdown.remaining() else { return }
        expiry = Task { [weak self] in
            try? await Task.sleep(for: .seconds(left))
            guard !Task.isCancelled else { return }
            self?.dismiss()
        }
    }

    private func clearOffer() {
        expiry?.cancel()
        expiry = nil
        offer = nil
    }

    private static func geometry(_ route: [String: JSONValue]) -> [Coordinates] { Coordinates.list(route["geometry"]) }
}
