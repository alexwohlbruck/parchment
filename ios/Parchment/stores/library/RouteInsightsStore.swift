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

    func clear() {
        profile = nil
        hover = nil
    }
}
