import SwiftUI
import WidgetKit

@main
struct ParchmentWidgets: WidgetBundle {
    var body: some Widget {
        GuidanceLiveActivityWidget()
        DepartureLiveActivityWidget()
        LeaveByWidget()
        NearbyDeparturesWidget()
        DeparturesWidget()
        DirectionsHomeControl()
        SearchControl()
    }
}
