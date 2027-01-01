import ParchmentKit
import SwiftUI

/// The place's Save button (`PlaceActions.vue`): Save, or Saved with the one collection's icon or a count, opening
/// the collection picker.
struct SaveButton: View {
    let place: Place

    @State private var picking = false

    private let saved = SavedPlaceActions()
    private let store = CollectionsStore.shared

    var body: some View {
        let target = SavedPlaceActions.Target(place: place)
        let ids = saved.collectionIds(for: target)
        let isSaved = saved.isSaved(target)
        Button { picking = true } label: {
            ActionTile {
                Image(systemName: isSaved ? "bookmark.fill" : "bookmark")
                    .font(.body.weight(.semibold))
                    .contentTransition(.symbolEffect(.replace))
                    .symbolEffect(.bounce, value: isSaved)
                    .overlay(alignment: .topTrailing) { badge(ids).offset(x: 10, y: -6) }
            } label: {
                Text(isSaved ? "general.saved" : "general.save")
            }
        }
        .accessibilityLabel(Text(isSaved ? "library.entities.collections.manage" : "general.save"))
        .sheet(isPresented: $picking) { CollectionPicker(target: target) }
        .task { await saved.loadPrivatePoints() }
    }

    @ViewBuilder
    private func badge(_ ids: [String]) -> some View {
        if ids.count == 1, let collection = store.collection(ids[0]) {
            ItemIcon(look: CollectionDisplay.icon(collection), size: .xxs, shape: .circle)
        } else if ids.count > 1 {
            Text(verbatim: "\(ids.count)")
                .scaledFont(10, weight: .bold, relativeTo: .caption2, cap: .accessibility1)
                .monospacedDigit()
                .foregroundStyle(Theme.primaryForeground)
                .padding(.horizontal, 4)
                .frame(minWidth: 16, minHeight: 16)
                .background(Theme.primary, in: .capsule)
        }
    }
}
