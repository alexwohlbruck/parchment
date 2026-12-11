import SwiftUI
import WidgetKit

@main
struct ParchmentWidgets: WidgetBundle {
    var body: some Widget {
        #if !targetEnvironment(macCatalyst)
        GuidanceLiveActivityWidget()
        DepartureLiveActivityWidget()
        #endif
        LeaveByWidget()
        NearbyDeparturesWidget()
        LineStatusWidget()
        WantToGoWidget()
        FriendsWidget()
        AroundYouWidget()
        YourWeekWidget()
        #if !targetEnvironment(macCatalyst)
        DirectionsHomeControl()
        SearchControl()
        #endif
    }
}
