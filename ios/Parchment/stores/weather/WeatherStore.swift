import Foundation
import Observation
import ParchmentKit

/// The reading at the map's centre, as `weather.service.ts` keeps it: refetched only when the map has moved far or
/// the reading has aged, cleared below zoom 9, hidden on a failed request.
@Observable
final class WeatherStore {
    static let shared = WeatherStore()

    private(set) var weather: WeatherData?
    private(set) var loading = false

    @ObservationIgnored private var cached: (data: WeatherData, taken: WeatherRefresh.Taken)?
    @ObservationIgnored private let service: WeatherService

    init(service: WeatherService = .shared) {
        self.service = service
    }

    /// The camera came to rest here. Cancelling the calling task drops the answer.
    func update(center: Coordinates, zoom: Double, now: Date = .now) async {
        guard zoom >= WeatherRefresh.minZoom else {
            weather = nil
            return
        }
        guard WeatherRefresh.shouldFetch(cached?.taken, center: center, zoom: zoom, now: now) else {
            weather = cached?.data
            return
        }
        loading = true
        defer { loading = false }
        do {
            let data = try await service.weather(at: center)
            try Task.checkCancellation()
            weather = data
            cached = (data, WeatherRefresh.Taken(at: center, time: now))
        } catch is CancellationError {
        } catch {
            weather = nil
        }
    }
}
