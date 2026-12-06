import SwiftUI

/// The widget's tab: every item as a card. Children page in 20 at a time as the list nears its end.
struct RelatedPlacesTab: View {
    let data: RelatedPlacesData
    let params: [String: String]

    @State private var children: [Place]
    @State private var hasMore: Bool
    @State private var isLoadingMore = false

    init(data: RelatedPlacesData, params: [String: String]) {
        self.data = data
        self.params = params
        _children = State(initialValue: data.children)
        _hasMore = State(initialValue: data.hasMore)
    }

    var body: some View {
        PlaceSection {
            ForEach(items, id: \.id) { PlaceRow(place: $0) }
            if isLoadingMore {
                ForEach(0..<3, id: \.self) { _ in skeletonRow }
            } else if hasMore {
                ProgressView()
                    .frame(maxWidth: .infinity, minHeight: 44)
                    .onAppear { Task { await loadMore() } }
            }
        }
    }

    private var items: [Place] {
        data.strategy == .children ? children : data.parents.map(RelatedPlaces.place)
    }

    /// A failed page is dropped; the next scroll to the end tries again.
    private func loadMore() async {
        guard !isLoadingMore, hasMore else { return }
        isLoadingMore = true
        defer { isLoadingMore = false }
        var query = params
        query["offset"] = String(children.count)
        guard let page: WidgetResponse<RelatedPlacesData> = try? await PlaceWidgetsService.fetch(.relatedPlaces, params: query)
        else { return }
        children += page.data.value.children
        hasMore = page.data.value.hasMore
    }

    private var skeletonRow: some View {
        HStack(spacing: 12) {
            Circle().fill(Color(.secondarySystemFill)).frame(width: 32, height: 32)
            VStack(alignment: .leading, spacing: 2) {
                Text(verbatim: "Placeholder name").font(.body.weight(.semibold))
                Text(verbatim: "Placeholder detail line").font(.subheadline)
            }
            Spacer(minLength: 0)
        }
        .frame(minHeight: 44)
        .redacted(reason: .placeholder)
        .shimmering()
        .accessibilityHidden(true)
    }
}
