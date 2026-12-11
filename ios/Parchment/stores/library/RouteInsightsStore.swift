import Foundation
import Observation

/// What a route's insights draw on the map (`useRouteInsightsLayer`): the line coloured by the chart's profile, and the
/// point under the finger on the chart.
@Observable
final class RouteInsightsStore {
    static let shared = RouteInsightsStore()

    struct Profile: Equatable {
        var geometry: [[Double]]
        var stops: [GradientStop]
    }

    var profile: Profile?
    var hover: [Double]?
    var color = TravelModeColors.color(RouteModes.walking)
    /// The chart drawing now; a page that has gone leaves the next page's drawing alone.
    var owner: UUID?

    func clear(_ owner: UUID) {
        guard self.owner == owner else { return }
        profile = nil
        hover = nil
        self.owner = nil
    }
}
