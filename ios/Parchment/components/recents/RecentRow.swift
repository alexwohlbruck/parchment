import SwiftUI

/// A recent as Apple Maps lists them: a round glyph, the title, and the subtitle and when on one line. Swipe or hold
/// to remove it.
struct RecentRow: View {
    let item: RecentItem
    var showsTime = true
    var badges: [IconLook] = []
    let onOpen: () -> Void
    let onRemove: () -> Void

    @Environment(\.colorScheme) private var colorScheme
    @Environment(\.locale) private var locale

    private let palette = CategoryPaletteStore.shared

    var body: some View {
        Button(action: onOpen) {
            HStack(spacing: 12) {
                icon
                    .sheetZoomSource(Self.zoomID(item))
                    .overlay(alignment: .topTrailing) {
                        if !badges.isEmpty { IconBadges(looks: badges).offset(x: 6, y: -4) }
                    }
                VStack(alignment: .leading, spacing: 1) {
                    Text(verbatim: item.label).font(.body).foregroundStyle(.primary)
                    if let subtitle = subtitle?.nilIfEmpty {
                        Text(verbatim: subtitle).font(.subheadline).foregroundStyle(.secondary)
                            .contentTransition(.numericText())
                    }
                }
                .lineLimit(1)
                Spacer(minLength: 0)
            }
            .frame(minHeight: 44)
            .contentShape(.rect)
        }
        .buttonStyle(.plain)
        .contextMenu {
            Button("general.open", systemImage: "arrow.up.right", action: onOpen)
            Button("general.remove", systemImage: "trash", role: .destructive, action: onRemove)
        }
        .swipeActions(edge: .trailing, allowsFullSwipe: true) {
            Button("general.remove", systemImage: "trash", role: .destructive, action: onRemove)
        }
    }

    static func zoomID(_ item: RecentItem) -> String { "recent:\(item.id)" }

    private var subtitle: String? {
        let relative = { (date: Date) in date.formatted(Date.RelativeFormatStyle(presentation: .named, unitsStyle: .wide).locale(locale)) }
        switch item {
        case .place(let entry):
            return showsTime ? RecentEntries.subtitle(entry.subtitle, at: entry.at, relative: relative) : entry.subtitle
        case .search(let entry):
            return showsTime ? RecentEntries.subtitle(nil, at: entry.at, relative: relative) : nil
        }
    }

    @ViewBuilder
    private var icon: some View {
        switch item {
        case .place(let entry):
            if let bullet = entry.bullet {
                Text(verbatim: bullet.label)
                    .font(.caption.weight(.bold))
                    .foregroundStyle(bullet.textColor.flatMap(Self.color) ?? .white)
                    .padding(.horizontal, 6)
                    .frame(minWidth: ItemIcon.Size.sm.tile, minHeight: ItemIcon.Size.sm.tile)
                    .background(bullet.color.flatMap(Self.color) ?? .gray, in: .capsule)
            } else {
                ItemIcon(entry.icon ?? "MapPin", iconPack: entry.iconPack ?? .lucide, size: .sm,
                         customColor: palette.color(entry.category ?? "default", dark: colorScheme == .dark), shape: .circle)
            }
        case .search(let entry):
            ItemIcon(searchIcon(entry), iconPack: entry.iconPack ?? .lucide, size: .sm,
                     customColor: palette.color(entry.iconCategory ?? "default", dark: colorScheme == .dark), shape: .circle,
                     imageURL: entry.kind == .brand ? entry.brandLogoUrl.flatMap(URL.init(string:)) : nil)
        }
    }

    private func searchIcon(_ entry: RecentSearchEntry) -> String {
        if let icon = entry.iconName { return icon }
        return switch entry.kind {
        case .category: "MapPin"
        case .brand: "Store"
        default: "History"
        }
    }

    private static func color(_ hex: String) -> Color? {
        CSSColor(hex.hasPrefix("#") ? hex : "#\(hex)").map { Color(uiColor: UIColor(css: $0)) }
    }
}

/// Opening a recent: a place opens its route seeded with what was kept; a search re-runs, by category or brand when it
/// was one (`recentSearchRoute`).
@MainActor
enum RecentOpener {
    static func open(_ item: RecentItem, router: Router = .shared) {
        switch item {
        case .place(let entry):
            guard let place = PlaceService.recentSeed(entry.id) else { return }
            PlaceService.shared.open(place, route: PlaceRoute.route(for: entry.id), router: router)
        case .search(let entry):
            router.push(route(entry))
        }
    }

    static func route(_ entry: RecentSearchEntry) -> AppRoute {
        if entry.kind == .category, let id = entry.categoryId {
            return SearchResults.route(categoryId: id, categoryName: entry.query, categoryIconCategory: entry.iconCategory)
        }
        if entry.kind == .brand, let key = entry.brandKey {
            return SearchResults.brandRoute(brandKey: key, brandName: entry.brandName ?? entry.query)
        }
        return SearchResults.route(query: entry.query)
    }
}
