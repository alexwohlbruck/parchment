import ParchmentKit
import SwiftUI

/// A recent as Apple Maps lists them: a round glyph, the title, and the subtitle and when on one line. Swipe or hold
/// to remove it.
struct RecentRow: View {
    let item: RecentItem
    var showsTime = true
    var badges: [IconLook] = []
    /// A Mac sidebar row: the system's type and height, a smaller glyph.
    var inSidebar = false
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
                VStack(alignment: .leading, spacing: inSidebar ? 0 : 1) {
                    Text(verbatim: item.label).font(inSidebar ? nil : .body).foregroundStyle(.primary)
                    if let subtitle = subtitle?.nilIfEmpty {
                        Text(verbatim: subtitle).font(inSidebar ? .caption : .subheadline).foregroundStyle(.secondary)
                            .contentTransition(.numericText())
                    }
                }
                .lineLimit(1)
                Spacer(minLength: 0)
            }
            .frame(minHeight: inSidebar ? nil : 44)
            .contentShape(.rect)
        }
        .buttonStyle(.plain)
        .hoverEffect(inSidebar ? .automatic : .highlight)
        .opensInNewWindow(route)
        .contextMenu {
            Button("general.open", systemImage: "arrow.up.right", action: onOpen)
            OpenInNewWindowButton(route: route)
            Button("general.remove", systemImage: "trash", role: .destructive, action: onRemove)
        }
        .swipeActions(edge: .trailing, allowsFullSwipe: true) {
            Button("general.remove", systemImage: "trash", role: .destructive, action: onRemove)
        }
    }

    static func zoomID(_ item: RecentItem) -> String { "recent:\(item.id)" }

    private var route: AppRoute {
        switch item {
        case .place(let entry): PlaceRoute.route(for: entry.id)
        case .search(let entry): RecentOpener.route(entry)
        }
    }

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
                RouteBullet(label: bullet.label, color: bullet.color, textColor: bullet.textColor, size: .md)
                    .frame(minWidth: iconSize.tile)
            } else {
                ItemIcon(entry.icon ?? "MapPin", iconPack: entry.iconPack ?? .lucide, size: iconSize,
                         customColor: palette.color(entry.category ?? "default", dark: colorScheme == .dark), shape: .circle)
            }
        case .search(let entry):
            ItemIcon(searchIcon(entry), iconPack: entry.iconPack ?? .lucide, size: iconSize,
                     customColor: palette.color(entry.iconCategory ?? "default", dark: colorScheme == .dark), shape: .circle,
                     imageURL: entry.kind == .brand ? entry.brandLogoUrl.flatMap(URL.init(string:)) : nil)
        }
    }

    private var iconSize: ItemIcon.Size { inSidebar ? .xs : .sm }

    private func searchIcon(_ entry: RecentSearchEntry) -> String {
        if let icon = entry.iconName { return icon }
        return switch entry.kind {
        case .category: "MapPin"
        case .brand: "Store"
        default: "History"
        }
    }
}

/// Opening a recent: a place opens its route seeded with what was kept; a search re-runs, by category or brand when it
/// was one (`recentSearchRoute`).
@MainActor
enum RecentOpener {
    static func open(_ item: RecentItem, in scope: WindowScope) {
        switch item {
        case .place(let entry):
            guard let place = PlaceService.recentSeed(entry.id) else { return }
            scope.places.open(place, route: PlaceRoute.route(for: entry.id))
        case .search(let entry):
            scope.router.push(route(entry))
        }
    }

    static func route(_ entry: RecentSearchEntry) -> AppRoute {
        if entry.kind == .category, let id = entry.categoryId {
            return SearchResults.route(categoryId: id, categoryName: entry.query, categoryIconCategory: entry.iconCategory)
        }
        if entry.kind == .ask {
            return .ask(AskQuery(question: entry.query, thread: entry.row["threadId"]?.stringValue))
        }
        if entry.kind == .brand, let key = entry.brandKey {
            return SearchResults.brandRoute(brandKey: key, brandName: entry.brandName ?? entry.query)
        }
        return SearchResults.route(query: entry.query)
    }
}
