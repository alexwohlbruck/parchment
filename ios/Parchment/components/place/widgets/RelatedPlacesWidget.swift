import ParchmentKit
import SwiftUI

/// What a related-places widget shows and the tab it registers, as `RelatedPlacesWidget.vue` works them out.
struct RelatedPlacesInfo {
    let data: RelatedPlacesData
    let placeName: String?

    var hasResults: Bool { !data.children.isEmpty || !data.parents.isEmpty }

    var tabId: String { "related:\(data.strategy.rawValue)" }

    /// The tab a loaded related-places widget registers.
    static func tabId(_ widget: PlaceWidgetsModel.Widget) -> String? {
        guard case .loaded(.related(let data)) = widget.state else { return nil }
        return "related:\(data.strategy.rawValue)"
    }

    var heading: String {
        switch data.strategy {
        case .children:
            placeName.map { t("place.related.insideName", ["name": $0]) } ?? String(localized: "place.related.insideThisPlace")
        case .parent: String(localized: "place.related.locatedIn")
        case .admin: String(localized: "place.related.partOf")
        }
    }

    private var children: [Place] { RelatedPlaces.children(data.children) }

    private var itemCount: Int { data.strategy == .children ? children.count : data.parents.count }

    /// Shown when there is more than the preview holds, with `+` when the server has more.
    var countBadge: String? {
        guard data.hasMore || itemCount > 3 else { return nil }
        return "\(itemCount)\(data.hasMore ? "+" : "")"
    }

    /// Up to three children, or every parent.
    var preview: [Place] {
        data.strategy == .children ? Array(children.prefix(3)) : data.parents.map(RelatedPlaces.place)
    }
}

/// The preview: a heading with See all, which pushes the full list, over a grouped list of the first places.
struct RelatedPlacesWidget: View {
    let place: Place
    let data: RelatedPlacesData
    let onSelectTab: (String) -> Void

    var body: some View {
        let info = RelatedPlacesInfo(data: data, placeName: place.name?.value.nilIfEmpty)
        if info.hasResults {
            VStack(alignment: .leading, spacing: 8) {
                HStack(alignment: .firstTextBaseline, spacing: 8) {
                    SectionHeader(verbatim: info.heading, count: info.countBadge)
                    if info.countBadge != nil {
                        Button("general.seeAll") { onSelectTab(info.tabId) }
                            .font(.body)
                            .buttonStyle(.borderless)
                    }
                }
                PlaceSection {
                    ForEach(info.preview, id: \.id) { PlaceRow(place: $0) }
                }
            }
        }
    }
}
