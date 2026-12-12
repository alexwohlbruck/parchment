import ParchmentKit
import SwiftUI

/// A recent from the phone (13d): a place opens its route, a search runs again.
struct RecentRow: View {
    let recent: WatchContext.Recent

    var body: some View {
        if let page {
            NavigationLink(value: page) {
                Label {
                    VStack(alignment: .leading) {
                        Text(verbatim: recent.title)
                            .lineLimit(2)
                        if let subtitle = recent.subtitle {
                            Text(verbatim: subtitle)
                                .font(.footnote)
                                .foregroundStyle(.secondary)
                                .lineLimit(1)
                        }
                    }
                } icon: {
                    Image(systemName: recent.kind == .search ? "magnifyingglass" : "clock")
                        .foregroundStyle(.secondary)
                }
            }
        }
    }

    private var page: WatchPage? {
        switch recent.kind {
        case .place: recent.coordinates.map { .route(WatchDestination(name: recent.title, coordinates: $0), subtitle: recent.subtitle) }
        case .search: (recent.query ?? recent.title).nilIfEmpty.map { .results(.text($0)) }
        }
    }
}
