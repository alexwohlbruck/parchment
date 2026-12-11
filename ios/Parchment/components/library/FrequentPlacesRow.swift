import SwiftUI

/// `FrequentPlacesRow.vue` as Apple Maps' Favorites: a round button per frequent with its name below, then Add.
/// Open, change and remove sit in the context menu.
struct FrequentPlacesRow: View {
    /// The leading edge the circles line up with.
    var inset: CGFloat = 16

    @State private var setting: FrequentType?

    private let bookmarks = BookmarksStore.shared
    private let saved = SavedPlaceActions()

    private static let itemWidth: CGFloat = 64

    /// Keeps its height while bookmarks load, so the dashboard's half height measured around it stays put.
    var body: some View {
        ScrollView(.horizontal) {
            HStack(alignment: .top, spacing: 8) {
                if bookmarks.hasLoaded {
                    ForEach(bookmarks.frequents) { tile($0) }
                    addTile
                } else {
                    addTile.hidden().accessibilityHidden(true)
                }
            }
            .padding(.horizontal, inset - (Self.itemWidth - ItemIcon.Size.lg.tile) / 2)
        }
        .scrollIndicators(.hidden)
        .sheet(item: $setting) { SetFrequentSheet(type: $0) }
    }

    private func tile(_ bookmark: Bookmark) -> some View {
        let meta = Frequents.chipMeta(bookmark)
        let title = meta.labelKey.map { String(localized: String.LocalizationValue($0)) } ?? meta.title ?? ""
        return Button { open(bookmark) } label: {
            item(Text(verbatim: title)) {
                ItemIcon(look: meta.look, size: .lg, shape: .circle)
                    .sheetZoomSource(Self.zoomID(bookmark))
            }
        }
        .buttonStyle(.plain)
        .hoverEffect(.lift)
        .contextMenu {
            Button("general.open", systemImage: "arrow.up.right") { open(bookmark) }
            if let type = bookmark.frequentType, type != .custom {
                Button("general.edit", systemImage: "pencil") { setting = type }
            }
            Button("general.remove", systemImage: "trash", role: .destructive) { Task { await saved.clearFrequent(bookmark) } }
        }
        .accessibilityLabel(Text(verbatim: title))
    }

    private var addTile: some View {
        Menu {
            ForEach(FrequentType.allCases, id: \.self) { type in
                Button(LocalizedStringKey(Frequents.meta(type).labelKey), systemImage: Self.symbol(type)) { setting = type }
            }
        } label: {
            item(Text("general.add")) {
                Image(systemName: "plus")
                    .font(.title3.weight(.semibold))
                    .foregroundStyle(.tint)
                    .frame(width: ItemIcon.Size.lg.tile, height: ItemIcon.Size.lg.tile)
                    .background(.fill.tertiary, in: .circle)
            }
        }
        .buttonStyle(.plain)
        .hoverEffect(.lift)
        .accessibilityLabel(Text("dashboard.yourPlaces.add"))
    }

    private func item(_ title: Text, @ViewBuilder glyph: () -> some View) -> some View {
        VStack(spacing: 6) {
            glyph()
            title.font(.footnote.weight(.medium)).foregroundStyle(.primary).lineLimit(1)
        }
        .frame(width: Self.itemWidth)
        .contentShape(.rect)
    }

    static func symbol(_ type: FrequentType) -> String {
        switch type {
        case .home: "house"
        case .work: "briefcase"
        case .school: "graduationcap"
        case .custom: "star"
        }
    }

    private static func zoomID(_ bookmark: Bookmark) -> String { "frequent:\(bookmark.id)" }

    /// Until Directions lands, a tile opens its place.
    private func open(_ bookmark: Bookmark) {
        guard let (place, route) = BookmarkSeed.place(bookmark) else { return }
        SheetZoom.shared.sourceID = Self.zoomID(bookmark)
        PlaceService.shared.open(place, route: route)
    }
}

extension FrequentType: Identifiable {
    var id: String { rawValue }
}
