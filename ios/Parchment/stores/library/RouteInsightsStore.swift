import Foundation
import Observation
import SwiftUI

/// What a route's insights draw on the map (`useRouteInsightsLayer`): the line coloured by the chart's profile, a picked
/// climb, and the point under the finger on the chart or the turn last tapped.
@Observable
final class RouteInsightsStore {
    static let shared = RouteInsightsStore()

    struct Profile: Equatable {
        var geometry: [[Double]]
        var stops: [GradientStop]
    }

    var profile: Profile?
    var hover: [Double]?
    var highlight: [[Double]]?
    /// The climb picked in the list, shaded on the chart.
    var selectedClimb: Int?
    /// The turn last tapped, marked on the map while the chart is idle.
    var pinned: [Double]?
    var color = TravelModeColors.color(RouteModes.walking)
    /// The chart drawing now; a page that has gone leaves the next page's drawing alone.
    var owner: UUID?

    /// The host list's selection, which only climb rows answer to.
    var climbSelection: Binding<Int?> {
        Binding(get: { self.selectedClimb }, set: { self.selectedClimb = $0 })
    }

    func clear(_ owner: UUID) {
        guard self.owner == owner else { return }
        profile = nil
        hover = nil
        highlight = nil
        selectedClimb = nil
        pinned = nil
        self.owner = nil
    }
}
