import Foundation
import Observation
import ParchmentKit

/// Parking near the end of a drive or ride (`useParkingOffer.ts`, `useParkingSearch.ts`): where a spot should lead,
/// whether to suggest it unasked, the spots found, and parking at one.
@Observable
final class ParkingStore {
    static let shared = ParkingStore()

    private(set) var options: [ParkingOption] = []
    private(set) var places: [Place] = []
    private(set) var isLoading = false
    private(set) var failed = false
    /// The spot being parked at; the rest wait until it settles.
    private(set) var parking: String?
    private var dismissedFor: Coordinates?

    @ObservationIgnored private let guidance: GuidanceStore
    @ObservationIgnored private let search: RouteSearchService

    init(guidance: GuidanceStore = .shared, search: RouteSearchService = .shared) {
        self.guidance = guidance
        self.search = search
    }

    private var segmentIndex: Int? {
        guard let session = guidance.session, let puck = guidance.puck else { return nil }
        return session.route.segment(at: puck.s)?.index
    }

    var destination: ParkingDestination? {
        guard let session = guidance.session, let index = segmentIndex else { return nil }
        return Parking.destination(session.segments, index: index)
    }

    var isOffered: Bool {
        guard guidance.status == .navigating, let destination, dismissedFor != destination.location, let session = guidance.session,
              let puck = guidance.puck, let span = session.route.segment(at: puck.s)
        else { return false }
        return Parking.offersParking(session.segments, index: span.index, metersLeft: span.endDistance - puck.s)
    }

    func dismiss() { dismissedFor = destination?.location }

    func find() async {
        guard let destination else { return }
        let parking = destination.vehicle.parking
        isLoading = true
        failed = false
        defer { isLoading = false }
        do {
            places = try await search.near(presetId: parking.presetId, center: destination.location, radius: parking.searchMeters)
            options = Parking.options(places, destination: destination.location, vehicle: destination.vehicle)
        } catch {
            guard !(error is CancellationError) else { return }
            failed = true
            places = []
            options = []
        }
    }

    /// The found spots as places, in the order they're listed.
    var listedPlaces: [Place] { options.compactMap { option in places.first { $0.id == option.id } } }

    func park(_ option: ParkingOption, label: String) async -> Bool {
        parking = option.id
        defer { parking = nil }
        let parked = await guidance.parkAt(AddedStop(label: label, location: option.location))
        if parked { dismissedFor = destination?.location }
        return parked
    }
}
