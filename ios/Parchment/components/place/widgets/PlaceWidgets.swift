import SwiftUI

/// The place's widgets in the server's order, as `PlaceWidgets.vue`: a skeleton while an async one loads.
struct PlaceWidgets: View {
    let place: Place
    let widgets: [PlaceWidgetsModel.Widget]
    let onSelectTab: (String) -> Void
    var stopBoard: StopBoardModel?
    var onOpenDepartures: () -> Void = {}

    var body: some View {
        ForEach(widgets) { widget in
            switch widget.state {
            case .loading(let height):
                RoundedRectangle(cornerRadius: 12, style: .continuous)
                    .fill(Color(.secondarySystemFill))
                    .frame(maxWidth: .infinity, minHeight: height)
                    .shimmering()
                    .accessibilityHidden(true)
            case .loaded(.related(let data)):
                RelatedPlacesWidget(place: place, data: data, onSelectTab: onSelectTab)
            case .loaded(.osmTags(let tags)):
                OsmTagsWidget(tags: tags)
            case .loaded(.bikeshare(let status)):
                PlaceBikeshare(status: status)
            case .loaded(.transit):
                if let stopBoard {
                    VStack(alignment: .leading, spacing: 8) {
                        if widget.offline { OfflineDataNotice(text: "offlineMaps.notice.departures") }
                        PlaceTransitCard(board: stopBoard, onOpenTab: onOpenDepartures)
                    }
                }
            case .hidden:
                EmptyView()
            }
        }
    }
}
