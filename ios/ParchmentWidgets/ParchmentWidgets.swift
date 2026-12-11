import SwiftUI
import WidgetKit

@main
struct ParchmentWidgets: WidgetBundle {
    var body: some Widget {
        GuidanceLiveActivityWidget()
        DepartureLiveActivityWidget()
        LeaveByWidget()
        NearbyDeparturesWidget()
        LineStatusWidget()
        WantToGoWidget()
        FriendsWidget()
        DirectionsHomeControl()
        SearchControl()
    }
}
