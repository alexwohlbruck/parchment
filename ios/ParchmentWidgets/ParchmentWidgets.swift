import SwiftUI
import WidgetKit

@main
struct ParchmentWidgets: WidgetBundle {
    var body: some Widget {
        GuidanceLiveActivityWidget()
        DepartureLiveActivityWidget()
        DeparturesWidget()
        TripTimeWidget()
        DirectionsHomeWidget()
        DirectionsHomeControl()
        SearchControl()
    }
}
