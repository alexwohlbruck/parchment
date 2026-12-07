import Foundation
import Observation

/// Replans a transit-only remainder from where the rider is every couple of minutes while off board, and offers a
/// clearly earlier plan for 12 s (`useBetterItinerary.ts`). It takes precedence over faster-route offers.
@Observable
final class BetterItineraryStore {
    static let shared = BetterItineraryStore()

    struct Offer: Equatable {
        var trip: TripOption
        /// The segment of the leg it replaces from.
        var from: Int
        var gainMs: Double
        var lines: [String]
        var countdown: OfferCountdown
    }

    /// A planned trip as better-itinerary compares it.
    struct Candidate: Itinerary {
        var trip: TripOption
        var segments: [TransitSegmentInput]
        var endMs: Double

        init(_ trip: TripOption) {
            self.trip = trip
            segments = trip.segments.map(TransitSegmentInput.init)
            endMs = trip.endTime.timeIntervalSince1970 * 1000
        }
    }

    private(set) var offer: Offer?

    static let offerSeconds = 12.0
    private static let dismissedFor: TimeInterval = 10 * 60

    @ObservationIgnored private let guidance: GuidanceStore
    @ObservationIgnored private let directions: DirectionsService
    @ObservationIgnored private var checker: Task<Void, Never>?
    @ObservationIgnored private var expiry: Task<Void, Never>?
    @ObservationIgnored private var dismissedUntil = Date.distantPast
    @ObservationIgnored private var foreground = true
    @ObservationIgnored private var checking = false

    init(guidance: GuidanceStore = .shared, directions: DirectionsService = .shared) {
        self.guidance = guidance
        self.directions = directions
    }

    func start() {
        guard checker == nil else { return }
        checker = Task { [weak self] in
            while !Task.isCancelled {
                try? await Task.sleep(for: .milliseconds(BetterItinerary.checkMs))
                await self?.check()
            }
        }
    }

    func stop() {
        checker?.cancel()
        checker = nil
        clearOffer()
    }

    /// On board, or with its own recovery card up.
    private var isBusy: Bool {
        switch guidance.transit {
        case .riding, .missedStop, .missedVehicle: true
        default: false
        }
    }

    func check() async {
        guard !checking, offer == nil, Date.now >= dismissedUntil, guidance.status == .navigating, !isBusy,
              let session = guidance.session, let puck = guidance.puck, let end = session.segments.last?.geometry.last
        else { return }
        let from = session.route.segment(at: puck.s)?.index ?? 0
        let remaining = Array(guidance.transitInputs.dropFirst(from))
        guard BetterItinerary.isTransitOnly(remaining) else { return }
        checking = true
        defer { checking = false }
        let now = Date.now
        let body = TripRequestBody(
            waypoints: [.init(location: puck.position, type: "origin", label: ""), .init(location: end, type: "destination", label: "")],
            selectedMode: SelectedMode.transit, excludedModes: [], availableVehicles: [], routingPreferences: .object([:]),
            preferredDepartureTime: ISODate.format(now), requestId: UUID().uuidString)
        guard let data = try? await directions.plan(body), guidance.session?.startedAt == session.startedAt else { return }
        let trips = TripResponse.tripsResponse(data, waypoints: []).trips.map(Candidate.init)
        guard let best = BetterItinerary.choose(remaining, trips, nowMs: now.timeIntervalSince1970 * 1000) else { return }
        offer = Offer(trip: best.itinerary.trip, from: from, gainMs: best.gainMs, lines: best.lines,
                      countdown: OfferCountdown(duration: Self.offerSeconds, paused: !foreground))
        if foreground { scheduleExpiry() }
    }

    func accept() {
        guard let offer else { return }
        clearOffer()
        guidance.takeItinerary(offer.trip.segments, from: offer.from)
    }

    func dismiss() {
        dismissedUntil = .now.addingTimeInterval(Self.dismissedFor)
        clearOffer()
    }

    /// Holds the countdown while the app is away and resumes it on return.
    func setForeground(_ isForeground: Bool) {
        guard isForeground != foreground else { return }
        foreground = isForeground
        guard var offer else { return }
        expiry?.cancel()
        expiry = nil
        if isForeground { offer.countdown.resume() } else { offer.countdown.pause() }
        self.offer = offer
        if isForeground { scheduleExpiry() }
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
}
