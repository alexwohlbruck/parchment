import Foundation
import ParchmentKit

/// Driving plans for the car (14h-a): routes to a place with alternatives, drive times for Frequents and search, all
/// without touching the phone's Directions.
final class CarPlanner {
    static let shared = CarPlanner()

    enum Failure: Error { case noLocation, offline }

    /// A row asks for its drive time at most this often.
    static let driveTimeTTL: TimeInterval = 5 * 60

    private let directions: DirectionsService
    private let search: SearchService
    private let location: LocationService
    private var driveTimes: [String: (seconds: Double?, at: Date)] = [:]

    init(directions: DirectionsService = .shared, search: SearchService = .shared, location: LocationService = .shared) {
        self.directions = directions
        self.search = search
        self.location = location
    }

    var here: Coordinates? { location.coordinates }

    /// Trips from here (or `origin`) to `place` in `mode`, as the planner returns them. The car's drives (`carOnly`) go
    /// to the door, never parking and walking.
    func plan(to place: CarPlace, mode: String = SelectedMode.driving, from origin: Coordinates? = nil, carOnly: Bool = true) async throws -> [TripOption] {
        guard let here = origin ?? here else { throw Failure.noLocation }
        guard !ConnectivityService.shared.status.isOffline else { throw Failure.offline }
        let routing = NavigationPreferencesStore.shared.routing.forMode(mode)
        let body = TripRequest.body(
            [TripStop(point: here, motion: location.startMotion), TripStop(point: place.coordinates, label: place.title, address: place.subtitle)],
            TripRequestInputs(selectedMode: mode, routingPreferences: carOnly ? CarTrips.routing(routing) : routing)
        )
        let data = try await directions.plan(body)
        let response = TripResponse.tripsResponse(data, waypoints: [Waypoint(point: here), Waypoint(point: place.coordinates)])
        return response.trips.map { Self.labelled($0, place.title) }
    }

    /// Names the destination after the place, for guidance's arrival and the lock screen.
    private static func labelled(_ trip: TripOption, _ title: String) -> TripOption {
        guard var last = trip.segments.last, last.end?["label"]?.stringValue == nil else { return trip }
        var end = last.end?.objectValue ?? [:]
        end["label"] = .string(title)
        last.end = .object(end)
        var labelled = trip
        labelled.segments[labelled.segments.count - 1] = last
        return labelled
    }

    /// The fastest drive to `place`, from a 5 min cache.
    func driveTime(to place: CarPlace) async -> Double? {
        if let cached = driveTimes[place.id], Date.now.timeIntervalSince(cached.at) < Self.driveTimeTTL { return cached.seconds }
        guard here != nil else { return nil }
        driveTimes[place.id] = (nil, .now)
        let seconds = (try? await plan(to: place))?.map(\.totalDuration).min()
        driveTimes[place.id] = (seconds, .now)
        return seconds
    }

    /// Places for the typed text, biased to `center`; offline, the saved areas' places.
    func places(matching query: String, near center: Coordinates) async -> (places: [CarPlace], offline: Bool) {
        let trimmed = query.trimmingCharacters(in: .whitespaces)
        guard !trimmed.isEmpty else { return ([], false) }
        if ConnectivityService.shared.status.isOffline {
            let found = await search.searchLocally(trimmed, near: center, saved: [], recents: RecentsStore.shared.places.entries)
            return (found.compactMap(Self.place), true)
        }
        let found = (try? await search.autocomplete(trimmed, near: center).results) ?? []
        let places = found.compactMap(Self.place)
        let words = trimmed.lowercased().split(whereSeparator: { $0.isWhitespace })
        guard places.isEmpty, !Task.isCancelled, words.count == 2, words[0].allSatisfy(\.isNumber),
              words[1].count >= 6, words[1].allSatisfy(\.isLetter) else { return (places, false) }
        let prefix = "\(words[0]) \(words[1].prefix(5))"
        let retry = (try? await search.autocomplete(prefix, near: center).results) ?? []
        return (retry.compactMap(Self.place).filter { place in
            let name = place.title.lowercased().split(whereSeparator: { $0.isWhitespace })
            guard name.count >= 2, name[0] == words[0] else { return false }
            let a = Array(words[1]), b = Array(name[1])
            if a.count != b.count { return abs(a.count - b.count) == 1 && a.difference(from: b).count == 1 }
            let indices = a.indices.filter { a[$0] != b[$0] }
            if indices.count <= 1 { return true }
            guard indices.count == 2, indices[1] == indices[0] + 1 else { return false }
            return a[indices[0]] == b[indices[1]] && a[indices[1]] == b[indices[0]]
        }, false)
    }

    func repeatSearch(_ entry: RecentSearchEntry, near center: Coordinates) async -> [CarPlace] {
        let matches: [Place]
        if let category = entry.categoryId {
            matches = (try? await RouteSearchService.shared.near(presetId: category, center: center, radius: 20000)) ?? []
        } else if let brand = entry.brandKey {
            matches = (try? await search.searchByBrand(.init(brandKey: brand, brandName: entry.brandName,
                                                             lat: center.lat, lng: center.lng)).results) ?? []
        } else {
            return await places(matching: entry.query, near: center).places
        }
        return matches.compactMap { place in
            guard let location = place.geometry?.value.center else { return nil }
            let address = place.address?.value.street1?.nilIfEmpty
            return CarPlace(id: place.id, title: place.name?.value.nilIfEmpty ?? address ?? entry.query,
                            subtitle: place.name == nil ? nil : address, coordinates: location)
        }
    }

    private static func place(_ result: AutocompleteResult) -> CarPlace? {
        guard result.transitLine == nil, let lat = result.lat, let lng = result.lng else { return nil }
        return CarPlace(id: result.id, title: result.title, subtitle: result.description?.nilIfEmpty, coordinates: Coordinates(lat: lat, lng: lng))
    }
}
