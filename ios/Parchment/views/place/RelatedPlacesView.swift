import SwiftUI

/// A place's related group in full, as `RelatedPlacesTab.vue`: every child or parent, children paging in as the list
/// nears its end.
struct RelatedPlacesView: View {
    let place: AppRoute
    let tab: String

    private let store = RelatedPlacesStore.shared

    var body: some View {
        let group = store.group(place: place, tab: tab)
        ScrollView {
            if let group {
                RelatedPlacesTab(data: group.data, params: group.params)
                    .padding(.horizontal, 16)
                    .padding(.vertical, 8)
            }
        }
        .pageBar(title: Text(verbatim: group?.heading ?? ""))
        .toolbarTitleDisplayMode(.inline)
    }
}
