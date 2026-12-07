import SwiftUI

/// `FrequentPlacesRow.vue`: one tile per frequent, then an add tile that collapses to a button once there are two.
struct FrequentPlacesRow: View {
    @State private var setting: FrequentType?

    private let bookmarks = BookmarksStore.shared
    private let saved = SavedPlaceActions()

    var body: some View {
        if bookmarks.hasLoaded {
            ScrollView(.horizontal) {
                HStack(spacing: 8) {
                    ForEach(bookmarks.frequents) { tile($0) }
                    addTile
                }
                .padding(.horizontal, 16)
            }
            .scrollIndicators(.hidden)
            .sheet(item: $setting) { SetFrequentSheet(type: $0) }
        }
    }

    private func tile(_ bookmark: Bookmark) -> some View {
        let meta = Frequents.chipMeta(bookmark)
        let title = meta.labelKey.map { String(localized: String.LocalizationValue($0)) } ?? meta.title ?? ""
        let subtitle = bookmark.frequentType == .custom ? bookmark.address : bookmark.address?.nilIfEmpty ?? bookmark.name
        return Button { open(bookmark) } label: {
            HStack(spacing: 10) {
                ItemIcon(look: meta.look, size: .xs, variant: .ghost)
                VStack(alignment: .leading, spacing: 1) {
                    Text(verbatim: title).font(.subheadline.weight(.medium)).foregroundStyle(.primary).lineLimit(1)
                    if let subtitle = subtitle?.nilIfEmpty {
                        Text(verbatim: subtitle).font(.caption).foregroundStyle(.secondary).lineLimit(1)
                    }
                }
                Spacer(minLength: 0)
                Menu { menu(bookmark, title: title) } label: {
                    Image(systemName: "ellipsis").font(.footnote).foregroundStyle(.secondary).frame(width: 24, height: 32)
                }
                .accessibilityLabel(Text("general.more"))
            }
            .padding(.leading, 10)
            .padding(.trailing, 4)
            .frame(width: 176, height: 52, alignment: .leading)
            .background(.fill.quaternary, in: .rect(cornerRadius: 14, style: .continuous))
            .contentShape(.rect(cornerRadius: 14, style: .continuous))
        }
        .buttonStyle(.plain)
        .contextMenu { menu(bookmark, title: title) }
    }

    @ViewBuilder
    private func menu(_ bookmark: Bookmark, title: String) -> some View {
        Section(title) {
            Button("general.open", systemImage: "arrow.up.right") { open(bookmark) }
            Button("general.remove", systemImage: "trash", role: .destructive) { Task { await saved.clearFrequent(bookmark) } }
        }
    }

    @ViewBuilder
    private var addTile: some View {
        let compact = bookmarks.frequents.count >= 2
        Menu {
            ForEach(FrequentType.allCases, id: \.self) { type in
                Button(LocalizedStringKey(Frequents.meta(type).labelKey), systemImage: Self.symbol(type)) { setting = type }
            }
        } label: {
            if compact {
                Image(systemName: "plus").font(.footnote.weight(.semibold)).frame(width: 36, height: 36)
                    .background(.fill.quaternary, in: .circle)
            } else {
                Label("dashboard.yourPlaces.add", systemImage: "plus")
                    .font(.subheadline.weight(.medium))
                    .frame(width: 176, height: 52)
                    .overlay(RoundedRectangle(cornerRadius: 14, style: .continuous).strokeBorder(style: StrokeStyle(lineWidth: 1, dash: [4, 3])).foregroundStyle(.tertiary))
            }
        }
        .foregroundStyle(.secondary)
        .accessibilityLabel(Text("dashboard.yourPlaces.add"))
    }

    static func symbol(_ type: FrequentType) -> String {
        switch type {
        case .home: "house"
        case .work: "briefcase"
        case .school: "graduationcap"
        case .custom: "star"
        }
    }

    /// Until Directions lands, a tile opens its place.
    private func open(_ bookmark: Bookmark) {
        guard let (place, route) = BookmarkSeed.place(bookmark) else { return }
        PlaceService.shared.open(place, route: route)
    }
}

extension FrequentType: Identifiable {
    var id: String { rawValue }
}
