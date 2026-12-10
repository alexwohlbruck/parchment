import SwiftUI
import WidgetKit

@main
struct ParchmentWidgets: WidgetBundle {
    var body: some Widget {
        GuidanceLiveActivityWidget()
        DepartureLiveActivityWidget()
        LeaveByWidget()
        DeparturesWidget()
        TripTimeWidget()
        DirectionsHomeWidget()
        DirectionsHomeControl()
        SearchControl()
    }
}
