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
        ScrollView {
            VStack(alignment: .leading, spacing: 24) {
                header
                library
                recents
            }
            .padding(.horizontal, 16)
            .padding(.top, 14)
            .padding(.bottom, 24)
        }
        .scrollBounceBehavior(.basedOnSize)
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
                TextField("Search nearby", text: $query)
                    .focused($searchFocused)
                    .submitLabel(.search)
                    .autocorrectionDisabled()
            }
            .padding(.horizontal, 14)
            .frame(height: 44)
            .background(.fill.tertiary, in: .capsule)

            Button {
                router.push(.settings)
            } label: {
                Image(systemName: "person.crop.circle.fill")
                    .font(.system(size: 36))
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
