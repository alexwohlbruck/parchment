import SwiftUI

struct DashboardHome: View {
    var isCollapsed: Bool
    var onSearchFocus: () -> Void

    @State private var query = ""
    @FocusState private var searchFocused: Bool

    private let router = Router.shared

    private let libraryTiles: [LibraryTile] = [
        LibraryTile(title: "Collections", systemImage: "folder", color: .cobalt),
        LibraryTile(title: "Routes", systemImage: "point.topleft.down.to.point.bottomright.curvepath", color: .forest),
        LibraryTile(title: "Layers", systemImage: "square.3.layers.3d", color: .coral),
        LibraryTile(title: "Canvases", systemImage: "map", color: .iris),
    ]

    var body: some View {
        GeometryReader { geometry in
            let edge = headerInset(sheetHeight: geometry.size.height)
            VStack(spacing: 0) {
                header
                    .padding(edge)
                    .offset(y: isCollapsed ? -MobileNavigation.peekContentDrop : 0)
                if !isCollapsed {
                    ScrollView {
                        VStack(alignment: .leading, spacing: 24) {
                            library
                            recents
                        }
                        .padding(.horizontal, edge)
                        .padding(.top, 12)
                        .padding(.bottom, 24)
                    }
                    .scrollBounceBehavior(.basedOnSize)
                }
            }
        }
        .ignoresSafeArea(edges: .bottom)
        .onChange(of: searchFocused) { _, focused in
            if focused { onSearchFocus() }
        }
        .onChange(of: isCollapsed) { _, collapsed in
            if collapsed { searchFocused = false }
        }
    }

    private func headerInset(sheetHeight: CGFloat) -> CGFloat {
        guard isCollapsed else { return MobileNavigation.inset }
        return max((sheetHeight - MobileNavigation.searchHeight) / 2, 0)
    }

    private var header: some View {
        HStack(spacing: 10) {
            HStack(spacing: 8) {
                Image(systemName: "magnifyingglass")
                    .foregroundStyle(.secondary)
                TextField("Search nearby", text: $query)
                    .focused($searchFocused)
                    .submitLabel(.search)
                    .autocorrectionDisabled()
            }
            .padding(.horizontal, 16)
            .frame(height: MobileNavigation.searchHeight)
            .background(.fill.tertiary, in: .capsule)

            Button {
                router.push(.settings)
            } label: {
                Image(systemName: "person.crop.circle.fill")
                    .resizable()
                    .frame(width: MobileNavigation.searchHeight, height: MobileNavigation.searchHeight)
                    .symbolRenderingMode(.hierarchical)
                    .foregroundStyle(.secondary)
            }
            .buttonStyle(.plain)
            .accessibilityLabel("Account and settings")
        }
    }

    private var library: some View {
        VStack(alignment: .leading, spacing: 8) {
            SectionHeader(title: "Library")
            LazyVGrid(columns: [GridItem(.flexible(), spacing: 8), GridItem(.flexible(), spacing: 8)], spacing: 8) {
                ForEach(libraryTiles) { tile in
                    HStack(spacing: 12) {
                        ItemIcon(systemImage: tile.systemImage, color: tile.color)
                        Text(tile.title)
                            .font(.subheadline.weight(.medium))
                        Spacer(minLength: 0)
                    }
                    .padding(12)
                    .background(.fill.quaternary, in: .rect(cornerRadius: 16, style: .continuous))
                }
            }
        }
    }

    private var recents: some View {
        VStack(alignment: .leading, spacing: 8) {
            SectionHeader(title: "Recents")
            Text("Places and searches you open show up here")
                .font(.subheadline)
                .foregroundStyle(.secondary)
        }
    }
}

private struct LibraryTile: Identifiable {
    let title: String
    let systemImage: String
    let color: ThemeColor

    var id: String { title }
}
