import ParchmentKit
import SwiftUI

/// A saved place or a frequent: its icon in its colour, its name, and its travel time under it. A frequent opens its
/// route in one tap (31b); a saved place opens its page (31o).
struct PlaceRow: View {
    let place: WatchContext.Place
    let time: WatchTravelTime

    var body: some View {
        NavigationLink(value: page) {
            Label {
                VStack(alignment: .leading) {
                    Text(verbatim: place.name)
                        .lineLimit(2)
                    if let text = time.text {
                        Text(verbatim: text)
                            .font(.footnote)
                            .foregroundStyle(.secondary)
                            .redacted(reason: time == .loading ? .placeholder : [])
                    }
                }
            } icon: {
                Image(systemName: Self.symbol(place.kind))
                    .foregroundStyle(Self.tint(place.kind))
            }
        }
        .accessibilityElement(children: .ignore)
        .accessibilityLabel(time == .loading ? place.name : time.spoken(name: place.name))
    }

    private var page: WatchPage {
        place.kind == .saved
            ? .place(WatchPlaceRef(place))
            : .route(WatchDestination(name: place.name, coordinates: place.coordinates), subtitle: place.subtitle)
    }

    static func symbol(_ kind: WatchContext.Place.Kind) -> String {
        switch kind {
        case .home: "house.fill"
        case .work: "briefcase.fill"
        case .school: "graduationcap.fill"
        case .custom: "star.fill"
        case .saved: "mappin.circle.fill"
        }
    }

    static func tint(_ kind: WatchContext.Place.Kind) -> Color {
        switch kind {
        case .home: .blue
        case .work: .indigo
        case .school: .green
        case .custom: .orange
        case .saved: .red
        }
    }
}
