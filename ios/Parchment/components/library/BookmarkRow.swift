import ParchmentKit
import SwiftUI

/// `BookmarkCard.vue` as a compact place row: its look, other collections as badges, the frequent type and the
/// address, and Remove from collection for those who can write.
struct BookmarkRow<Menu: View>: View {
    let bookmark: Bookmark
    let badges: [IconLook]
    var onOpen: () -> Void
    @ViewBuilder var menu: () -> Menu

    var body: some View {
        let meta = Frequents.chipMeta(bookmark)
        Button(action: onOpen) {
            HStack(spacing: 12) {
                ItemIcon(look: meta.look, size: .md)
                    .overlay(alignment: .topTrailing) {
                        if !badges.isEmpty { IconBadges(looks: badges).offset(x: 6, y: -5) }
                    }
                VStack(alignment: .leading, spacing: 2) {
                    Text(verbatim: bookmark.name)
                        .font(.body.weight(.medium))
                        .foregroundStyle(.primary)
                        .lineLimit(1)
                    secondLine
                }
                Spacer(minLength: 0)
            }
            .frame(minHeight: 44)
            .contentShape(.rect)
        }
        .buttonStyle(.plain)
        .hoverEffect(.highlight)
        .opensInNewWindow(route)
        .contextMenu {
            OpenInNewWindowButton(route: route)
            menu()
        }
        .swipeActions(edge: .trailing, allowsFullSwipe: false) { menu() }
    }

    private var route: AppRoute? { BookmarkSeed.place(bookmark)?.1 }

    @ViewBuilder
    private var secondLine: some View {
        let type = bookmark.frequentType.map { String(localized: String.LocalizationValue(Frequents.meta($0).labelKey)).capitalizedFirst }
        if type != nil || bookmark.address?.nilIfEmpty != nil {
            HStack(spacing: 4) {
                if let type { Text(verbatim: type) }
                if type != nil, bookmark.address?.nilIfEmpty != nil { Text(verbatim: "·") }
                if let address = bookmark.address?.nilIfEmpty {
                    Image(systemName: "mappin").font(.caption2)
                    Text(verbatim: address).lineLimit(1)
                }
            }
            .font(.subheadline)
            .foregroundStyle(.secondary)
        }
    }
}

/// `PlaceTypeFilter.vue`: toggle capsules, none selected meaning all.
struct PlaceTypeFilterBar: View {
    let facets: [PlaceTypeFilter.Facet]
    @Binding var selected: Set<String>

    var body: some View {
        ScrollView(.horizontal) {
            HStack(spacing: 6) {
                ForEach(facets) { facet in
                    let on = selected.contains(facet.key)
                    Button {
                        if on { selected.remove(facet.key) } else { selected.insert(facet.key) }
                    } label: {
                        HStack(spacing: 6) {
                            ItemIcon(look: facet.look, size: .xs, shape: .circle)
                            Text(verbatim: facet.label)
                            Text(verbatim: "\(facet.count)").foregroundStyle(.secondary).monospacedDigit()
                        }
                        .font(.subheadline)
                        .padding(.leading, 4)
                        .padding(.trailing, 10)
                        .frame(height: 32)
                        .background(on ? AnyShapeStyle(Theme.primary.opacity(0.18)) : AnyShapeStyle(.fill.tertiary), in: .capsule)
                        .overlay(Capsule().strokeBorder(on ? Theme.primary : .clear, lineWidth: 1))
                    }
                    .buttonStyle(.plain)
                    .accessibilityAddTraits(on ? .isSelected : [])
                }
            }
            .padding(.horizontal, 16)
        }
        .scrollIndicators(.hidden)
        .accessibilityLabel(Text("library.collections.filterByType"))
        .sensoryFeedback(.selection, trigger: selected)
    }
}

/// `CollectionLockedNotice.vue`: a private collection this device can't open, with a way to unlock it.
struct CollectionLockedNotice: View {
    /// A shared collection names its sharer and has nothing to unlock: only they can share it again.
    var sharerName: String?
    var onUnlock: () -> Void

    var body: some View {
        VStack(spacing: 10) {
            Image(systemName: "lock.fill")
                .font(.title3)
                .foregroundStyle(.secondary)
                .frame(width: 48, height: 48)
                .background(.fill.tertiary, in: .circle)
            Text("library.entities.collections.lockedNotice.title")
                .font(.headline)
            if let sharerName {
                Text(verbatim: t("library.entities.collections.lockedNotice.reshare", ["name": sharerName]))
                    .font(.subheadline)
                    .foregroundStyle(.secondary)
                    .multilineTextAlignment(.center)
            } else {
                Text("library.entities.collections.lockedNotice.description")
                    .font(.subheadline)
                    .foregroundStyle(.secondary)
                    .multilineTextAlignment(.center)
                Button("library.entities.collections.lockedNotice.unlock", action: onUnlock)
                    .buttonStyle(.bordered)
                    .controlSize(.small)
            }
        }
        .frame(maxWidth: .infinity)
        .padding(.vertical, 24)
    }
}
