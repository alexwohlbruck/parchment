import SwiftUI

struct DashboardHome: View {
    var isCollapsed: Bool
    /// At half height only the library shows; what follows fades in as the sheet rises.
    var isHalf: Bool
    var onSearchFocus: () -> Void
    /// Where the library section ends, measured from the top of the sheet.
    var onLibraryBottom: (CGFloat) -> Void

    @State private var query = ""
    @FocusState private var searchFocused: Bool

    private static let sectionsTop: CGFloat = 12

    private let router = Router.shared

    private let libraryTiles: [DashboardTile] = [
        DashboardTile(title: "palette.commands.goto.pages.collections", systemImage: "folder", color: .cobalt, route: .library(tab: .collections)),
        DashboardTile(title: "palette.commands.goto.pages.routes", systemImage: "point.topleft.down.to.point.bottomright.curvepath", color: .forest, route: .library(tab: .routes)),
        DashboardTile(title: "palette.commands.goto.pages.layers", systemImage: "square.3.layers.3d", color: .coral, route: .library(tab: .layers)),
        DashboardTile(title: "palette.commands.goto.pages.canvases", systemImage: "map", color: .iris, route: .library(tab: .canvases)),
    ]

    /// Ask joins these once its feature can check the user's access.
    private let navigationTiles: [DashboardTile] = [
        DashboardTile(title: "directions.title", systemImage: "location.north", color: .forest, route: .directions),
        DashboardTile(title: "palette.commands.goto.pages.lookout", systemImage: "binoculars", color: .violet, route: .lookout),
        DashboardTile(title: "timeline.title", systemImage: "clock.arrow.circlepath", color: .amber, route: .timeline),
        DashboardTile(title: "offlineMaps.title", systemImage: "icloud.and.arrow.down", color: .cobalt, route: .offlineMaps),
        DashboardTile(title: "settings.title", systemImage: "gearshape", color: .parchment, route: .settings),
    ]

    var body: some View {
        VStack(spacing: 0) {
            header
                .padding(MobileNavigation.inset)
            ScrollView {
                VStack(alignment: .leading, spacing: 24) {
                    section("library.title", tiles: libraryTiles)
                        .onGeometryChange(for: CGFloat.self) { $0.size.height } action: { height in
                            onLibraryBottom(MobileNavigation.peekHeight + Self.sectionsTop + height)
                        }
                        .opacity(isCollapsed ? 0 : 1)
                    Group {
                        section("navigation.title", tiles: navigationTiles)
                        recents
                    }
                    .opacity(isCollapsed || isHalf ? 0 : 1)
                }
                .animation(.easeOut(duration: 0.2), value: isCollapsed)
                .animation(.easeOut(duration: 0.2), value: isHalf)
                .padding(.horizontal, MobileNavigation.inset)
                .padding(.top, Self.sectionsTop)
                .padding(.bottom, 24)
            }
            .scrollBounceBehavior(.basedOnSize)
            .scrollDisabled(isCollapsed)
        }
        .ignoresSafeArea(edges: .bottom)
        .onChange(of: searchFocused) { _, focused in
            if focused { onSearchFocus() }
        }
        .onChange(of: isCollapsed) { _, collapsed in
            if collapsed { searchFocused = false }
        }
    }

    private var header: some View {
        HStack(spacing: 10) {
            HStack(spacing: 8) {
                Image(systemName: "magnifyingglass")
                    .foregroundStyle(.secondary)
                TextField("dashboard.searchPlaceholder", text: $query)
                    .focused($searchFocused)
                    .submitLabel(.search)
                    .autocorrectionDisabled()
            }
            .padding(.horizontal, 16)
            .frame(height: MobileNavigation.searchHeight)
            .background(.fill.tertiary, in: .capsule)

            RecoveryWordsHint(size: MobileNavigation.searchHeight)
            AccountMenu(size: MobileNavigation.searchHeight)
        }
    }

    private func section(_ title: LocalizedStringKey, tiles: [DashboardTile]) -> some View {
        VStack(alignment: .leading, spacing: 8) {
            SectionHeader(title: title)
            LazyVGrid(columns: [GridItem(.flexible(), spacing: 8), GridItem(.flexible(), spacing: 8)], spacing: 8) {
                ForEach(tiles) { tile in
                    Button { router.push(tile.route) } label: {
                        HStack(spacing: 12) {
                            ItemIcon(systemImage: tile.systemImage, color: tile.color)
                            Text(tile.title)
                                .font(.subheadline.weight(.medium))
                                .foregroundStyle(.primary)
                            Spacer(minLength: 0)
                        }
                        .padding(12)
                        .background(.fill.quaternary, in: .rect(cornerRadius: 16, style: .continuous))
                        .contentShape(.rect(cornerRadius: 16, style: .continuous))
                    }
                    .buttonStyle(.plain)
                }
            }
        }
    }

    private var recents: some View {
        VStack(alignment: .leading, spacing: 8) {
            SectionHeader(title: "general.recents")
            Text("dashboard.recentsEmpty")
                .font(.subheadline)
                .foregroundStyle(.secondary)
        }
    }
}

private struct DashboardTile: Identifiable {
    let title: LocalizedStringKey
    let systemImage: String
    let color: ThemeColor
    let route: AppRoute

    var id: AppRoute { route }
}
