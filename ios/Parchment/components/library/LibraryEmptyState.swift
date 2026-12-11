import ParchmentKit
import SwiftUI

/// `LibraryEmptyState.vue`: nothing at all, with a create button, or nothing matching, with Clear search.
struct LibraryEmptyState: View {
    enum Kind {
        case nothing(systemImage: String, action: (() -> Void)?)
        case noMatch(clear: () -> Void)
        case message(systemImage: String, title: String)
    }

    let kind: Kind
    let singular: String
    let plural: String

    var body: some View {
        switch kind {
        case .nothing(let systemImage, let action):
            ContentUnavailableView {
                Label(t("library.empty.message", ["entityPlural": plural]).capitalizedFirst, systemImage: systemImage)
            } actions: {
                if let action {
                    Button(t("library.empty.action", ["entitySingular": singular]).capitalizedFirst, systemImage: "plus", action: action)
                        .buttonStyle(.bordered)
                        .controlSize(.small)
                }
            }
        case .noMatch(let clear):
            ContentUnavailableView {
                Label(t("library.empty.searchResults", ["entityPlural": plural]), systemImage: "magnifyingglass")
            } actions: {
                Button("general.clearSearch", action: clear)
                    .buttonStyle(.bordered)
                    .controlSize(.small)
            }
        case .message(let systemImage, let title):
            ContentUnavailableView(title, systemImage: systemImage)
        }
    }
}

/// The Sort menu every Library list shares (`LibraryListToolbar`): the active field has a check and its direction.
struct LibrarySortMenu: View {
    @Binding var sort: LibrarySort.State
    var fields: [LibrarySort.Field] = [.name, .updatedAt, .createdAt]

    var body: some View {
        Menu {
            ForEach(fields, id: \.self) { field in
                Button {
                    sort = LibrarySort.next(sort, picking: field)
                } label: {
                    if sort.by == field {
                        Label(title(field), systemImage: sort.order == .ascending ? "arrow.up" : "arrow.down")
                    } else {
                        Text(title(field))
                    }
                }
            }
        } label: {
            Label("general.sort", systemImage: "arrow.up.arrow.down")
        }
    }

    private func title(_ field: LibrarySort.Field) -> LocalizedStringKey {
        switch field {
        case .name: "general.name"
        case .updatedAt: "general.lastModified"
        case .createdAt: "general.dateAdded"
        case .distance: "library.sort.distance"
        }
    }
}
