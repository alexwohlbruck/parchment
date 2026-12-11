import SwiftUI

/// `FrequentPlacesRow.vue`: a tile per frequent, styled as the dashboard's Library tiles, then Add (13c *Frequents row design*).
/// A tap starts directions; Directions, Open and Remove sit in the context menu.
struct FrequentPlacesRow: View {
    @Environment(DirectionsStore.self) private var directions
    @Environment(Router.self) private var router
    @Environment(SheetZoom.self) private var zoom
    @Environment(WindowScope.self) private var scope
    /// The leading edge the tiles line up with; the row scrolls to the edges past it.
    var inset: CGFloat = 16
    /// Rows in a Mac sidebar's section rather than a strip of tiles.
    var inSidebar = false

    @State private var setting: FrequentType?

    private let bookmarks = BookmarksStore.shared
    private let saved = SavedPlaceActions()

    static let tileWidth: CGFloat = 160
    static let tileHeight: CGFloat = 60
    static let tilePadding: CGFloat = 12
    static let tileRadius: CGFloat = 16

    /// Keeps its height while bookmarks load, so the dashboard's half height measured around it stays put.
    var body: some View {
        if inSidebar { sidebarRows } else { strip }
    }

    private var sidebarRows: some View {
        Group {
            ForEach(bookmarks.frequents) { bookmark in
                let info = info(bookmark)
                Button { directions(bookmark) } label: {
                    Label {
                        VStack(alignment: .leading, spacing: 0) {
                            Text(verbatim: info.title)
                            if let subtitle = info.subtitle { Text(verbatim: subtitle).font(.caption).foregroundStyle(.secondary) }
                        }
                        .lineLimit(1)
                    } icon: {
                        ItemIcon(look: info.look, size: .xs, variant: .ghost)
                    }
                }
                .buttonStyle(.plain)
                .contextMenu { actions(bookmark) }
            }
            if bookmarks.hasLoaded {
                Menu { addMenu } label: { Label("dashboard.yourPlaces.add", systemImage: "plus") }
                    .menuStyle(.button)
                    .buttonStyle(.plain)
                    .menuIndicator(.hidden)
            }
        }
        .sheet(item: $setting) { SetFrequentSheet(type: $0) }
    }

    private var strip: some View {
        ScrollView(.horizontal) {
            HStack(spacing: 8) {
                if bookmarks.hasLoaded {
                    ForEach(bookmarks.frequents) { tile($0) }
                    addTile(compact: bookmarks.frequents.count >= 2)
                } else {
                    addTile(compact: false).hidden().accessibilityHidden(true)
                }
            }
            .scrollTargetLayout()
        }
        .contentMargins(.horizontal, inset, for: .scrollContent)
        .scrollTargetBehavior(.viewAligned)
        .scrollIndicators(.never)
        .sheet(item: $setting) { SetFrequentSheet(type: $0) }
    }

    private func info(_ bookmark: Bookmark) -> (title: String, subtitle: String?, look: IconLook) {
        let meta = Frequents.chipMeta(bookmark)
        let isCanonical = meta.labelKey != nil
        let title = meta.labelKey.map { String(localized: String.LocalizationValue($0)) } ?? meta.title ?? bookmark.name
        let subtitle = bookmark.address.flatMap { $0.isEmpty ? nil : $0 } ?? (isCanonical ? bookmark.name : nil)
        return (title, subtitle, meta.look)
    }

    @ViewBuilder
    private func actions(_ bookmark: Bookmark) -> some View {
        Button("directions.directions", systemImage: "arrow.triangle.turn.up.right.diamond") { directions(bookmark) }
        Button("general.open", systemImage: "arrow.up.right") { open(bookmark) }
        Button("general.remove", systemImage: "trash", role: .destructive) { Task { await saved.clearFrequent(bookmark) } }
    }

    @ViewBuilder
    private var addMenu: some View {
        ForEach(FrequentType.allCases, id: \.self) { type in
            Button(LocalizedStringKey(Frequents.meta(type).labelKey), systemImage: Self.symbol(type)) { setting = type }
        }
    }

    private func tile(_ bookmark: Bookmark) -> some View {
        let (title, subtitle, look) = info(bookmark)
        return Button { directions(bookmark) } label: {
            HStack(spacing: 12) {
                ItemIcon(look: look, size: .sm, variant: .ghost)
                VStack(alignment: .leading, spacing: 0) {
                    Text(verbatim: title).font(.subheadline.weight(.medium)).foregroundStyle(.primary)
                    if let subtitle {
                        Text(verbatim: subtitle).font(.footnote).foregroundStyle(.secondary)
                    }
                }
                .lineLimit(1)
                Spacer(minLength: 0)
            }
            .padding(Self.tilePadding)
            .frame(width: Self.tileWidth)
            .frame(minHeight: Self.tileHeight)
            .background(.fill.quaternary, in: Self.tileShape)
            .contentShape(.contextMenuPreview, Self.tileShape)
            .contentShape(Self.tileShape)
            .sheetZoomSource(Self.zoomID(bookmark))
        }
        .buttonStyle(.plain)
        .hoverEffect(.lift)
        .contextMenu { actions(bookmark) }
        .accessibilityElement(children: .combine)
    }

    private func addTile(compact: Bool) -> some View {
        Menu { addMenu } label: {
            HStack(spacing: 8) {
                Image(systemName: "plus").font(.subheadline.weight(.medium))
                if !compact { Text("dashboard.yourPlaces.add").font(.subheadline.weight(.medium)).lineLimit(1) }
            }
            .foregroundStyle(.secondary)
            .frame(width: compact ? Self.tileHeight : Self.tileWidth, height: Self.tileHeight)
            .overlay { Self.tileShape.strokeBorder(Color(uiColor: .separator), style: StrokeStyle(lineWidth: 1, dash: [6, 4])) }
            .contentShape(Self.tileShape)
        }
        .buttonStyle(.plain)
        .hoverEffect(.lift)
        .accessibilityLabel(Text("dashboard.yourPlaces.add"))
    }

    private static let tileShape = RoundedRectangle(cornerRadius: tileRadius, style: .continuous)

    static func symbol(_ type: FrequentType) -> String {
        switch type {
        case .home: "house"
        case .work: "briefcase"
        case .school: "graduationcap"
        case .custom: "star"
        }
    }

    private static func zoomID(_ bookmark: Bookmark) -> String { "frequent:\(bookmark.id)" }

    private func directions(_ bookmark: Bookmark) {
        guard let (place, _) = BookmarkSeed.place(bookmark), let point = bookmark.coordinates else { return }
        directions.directionsTo(place, at: point)
        if case .directions = router.route {} else { router.push(.directions()) }
    }

    private func open(_ bookmark: Bookmark) {
        guard let (place, route) = BookmarkSeed.place(bookmark) else { return }
        zoom.sourceID = Self.zoomID(bookmark)
        scope.places.open(place, route: route)
    }
}

extension FrequentType: Identifiable {
    var id: String { rawValue }
}
