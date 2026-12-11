import Foundation
import ParchmentKit
import UIKit

/// `ask.service.ts`: access, asking with the stream applied to the store as it arrives, and cancelling.
final class AskService {
    static let shared = AskService()

    private let api: ApiClient
    private let store: AskStore
    private var task: Task<Void, Never>?
    private var loading: Task<AskAccess?, Never>?

    init(api: ApiClient = .shared, store: AskStore = .shared) {
        self.api = api
        self.store = store
    }

    /// Quiet: a failure leaves access unknown and shows nothing.
    @discardableResult
    func loadAccess(fresh: Bool = false) async -> AskAccess? {
        if let access = store.access, !fresh { return access }
        if let loading, !fresh { return await loading.value }
        let request = Task { [api] in try? await api.get("/ask/access") as AskAccess }
        loading = request
        let access = await request.value
        loading = nil
        if let access { store.access = access }
        return access
    }

    func cancel() {
        task?.cancel()
        task = nil
    }

    func ask(_ question: String, followUp: Bool = false, skill: String? = nil, placeId: String? = nil, point: AskPoint? = nil) {
        cancel()
        let history = followUp ? AskReducer.history(store.exchanges) : nil
        store.start(question, skill: skill, placeId: placeId, point: point, followUp: followUp)
        let where_ = AskContext.current()
        let body = AskRequest(question: question, history: history, skill: skill, placeId: placeId, point: point, lat: where_.lat,
                              lng: where_.lng, here: where_.here, places: where_.places, units: where_.units)
        task = Task { [api, store] in
            let background = UIApplication.shared.beginBackgroundTask(withName: "ask")
            defer { UIApplication.shared.endBackgroundTask(background) }
            do {
                let bytes = try await api.stream("/ask", body: body)
                var parser = SseParser()
                var chunk: [UInt8] = []
                for try await byte in bytes {
                    chunk.append(byte)
                    guard byte == 0x0A else { continue }
                    for event in SseParser.events(parser.feed(chunk)) { self.apply(event) }
                    chunk.removeAll(keepingCapacity: true)
                }
                for event in SseParser.events(parser.feed(chunk + [0x0A, 0x0A])) { self.apply(event) }
                guard !Task.isCancelled else { return }
                store.apply(.done)
                AskHistoryStore.shared.record(threadId: store.threadId, createdAt: store.threadCreatedAt, exchanges: store.exchanges)
                if store.isOnMap, let place = AskText.loneWebPlace(store.current) {
                    PlaceService.shared.open(place, route: RelatedPlaces.route(place.id))
                }
            } catch let error as ApiClient.StreamError {
                await self.failed(error)
            } catch {
                guard !Task.isCancelled, !(error is CancellationError) else { return }
                store.fail(t("ask.error"))
            }
        }
    }

    /// Applies an event to the conversation, and its side effects: a proposed trip planned, the library following an
    /// archive (19c).
    private func apply(_ event: AskEvent) {
        store.apply(event)
        switch event {
        case .trip(let trip):
            if store.isOpen, let id = store.current?.id { preview(trip, exchange: id) }
        case .archived(let kind, let id, let archived):
            if kind == "route" { RoutesStore.shared.applyArchived(id, archived: archived) }
            if kind == "canvas" { CanvasesStore.shared.applyArchived(id, archived: archived) }
        default: break
        }
    }

    /// A reopened conversation's trip is planned again; its saved plan went stale.
    func replan(_ trip: AskTrip) {
        guard let id = store.current?.id else { return }
        var fresh = trip
        fresh.plan = nil
        preview(fresh, exchange: id)
    }

    /// `useAskTripPreview`: plans the trip as Directions does and draws only the one Ask proposes.
    private func preview(_ trip: AskTrip, exchange id: UUID) {
        let directions = DirectionsStore.shared
        let here = String(localized: "directions.currentLocation")
        let stops = AskTrips.waypoints(trip, currentLocation: directions.currentLocationStop()) {
            Waypoints.currentLocation(lat: $0.lat, lng: $0.lng, name: here)
        }
        Task { [store] in
            let trips = await directions.preview(stops: stops, departureTime: trip.time?.mode == "departAfter" ? trip.time?.at : nil,
                                                 kind: trip.kind, plan: trip.plan)
            guard store.exchanges.first(where: { $0.id == id })?.trip == trip else { return }
            let chosen = trips.flatMap { response in
                trip.tripIndex.flatMap { response.trips.indices.contains($0) ? response.trips[$0] : nil }
                    ?? AskTrips.proposedTrip(response.trips, kind: trip.kind, lines: trip.lines ?? [])
            }
            guard let trips, let chosen else { return store.setPlan(id, .failed) }
            store.setPlan(id, .planned(trips, tripId: chosen.id))
            directions.selectTrip(chosen.id)
        }
    }

    /// A refusal before the stream: the server's message, and access as it now stands.
    private func failed(_ error: ApiClient.StreamError) async {
        struct Body: Decodable { var message: String?; var reason: String?; var limit: Int?; var resetsAt: String? }
        let body = try? JSONDecoder().decode(Body.self, from: error.body)
        if error.status == 429, body?.reason == "quota-exceeded" {
            store.access = .quotaExceeded(limit: body?.limit ?? 0, resetsAt: body?.resetsAt ?? "")
        }
        store.fail(body?.message ?? t("ask.error"))
        if [403, 501].contains(error.status) { await loadAccess(fresh: true) }
    }
}

/// `useAskContext`: the map, the device's position and saved places when shared, and units, read fresh per question.
enum AskContext {
    static func current() -> AskWhere {
        let shareLocation = AskStore.preference("shareLocation")
        let center = MapStore.shared.engine?.center
        let fix = LocationService.shared.location
        let places = BookmarksStore.shared.frequents.prefix(10).compactMap { bookmark -> AskEndpoint? in
            guard let lat = bookmark.lat, let lng = bookmark.lng else { return nil }
            let meta = Frequents.chipMeta(bookmark)
            let name = meta.labelKey.map { t($0) } ?? meta.title ?? bookmark.name
            return AskEndpoint(lat: lat, lng: lng, name: String(name.prefix(60)))
        }
        return AskWhere(lat: center?.lat, lng: center?.lng,
                        here: shareLocation ? fix.map { AskPoint(lat: $0.coordinate.latitude, lng: $0.coordinate.longitude) } : nil,
                        places: shareLocation ? Array(places) : [], units: AppStore.shared.unitSystem.rawValue)
    }
}
