import ParchmentKit
import SwiftUI

/// `RouteCard.vue` as a compact row: the mode icon, the name with a lock when private, and the mode, distance and
/// description on one line.
struct RouteRow: View {
    let route: SavedRoute
    let actions: RouteActions

    var body: some View {
        HStack(spacing: 12) {
            ItemIcon(look: RouteModes.icon(route.mode), size: .md)
            VStack(alignment: .leading, spacing: 2) {
                HStack(spacing: 4) {
                    Text(verbatim: RouteEnvelope.title(route))
                        .font(.body.weight(.medium))
                        .lineLimit(1)
                    if route.isPrivate {
                        Image(systemName: "lock.fill")
                            .scaledFont(12, relativeTo: .caption)
                            .foregroundStyle(.secondary)
                            .accessibilityLabel(Text("library.privacy.schemes.user-e2ee.title"))
                    }
                }
                Text(verbatim: subtitle)
                    .font(.subheadline)
                    .foregroundStyle(.secondary)
                    .lineLimit(1)
            }
            Spacer(minLength: 0)
            Menu {
                RouteMenuItems(route: route, actions: actions)
            } label: {
                Image(systemName: "ellipsis")
                    .frame(width: 32, height: 32)
                    .contentShape(.rect)
            }
            .buttonStyle(.borderless)
            .foregroundStyle(.secondary)
            .accessibilityLabel(Text("general.more"))
        }
        .frame(minHeight: 44)
        .contentShape(.rect)
        .contextMenu { RouteMenuItems(route: route, actions: actions) }
        .swipeActions(edge: .trailing, allowsFullSwipe: false) {
            Button("general.delete", systemImage: "trash", role: .destructive) { actions.confirmDelete(route) }
            Button(route.isArchived ? "general.unarchive" : "general.archive",
                   systemImage: route.isArchived ? "tray.and.arrow.up" : "archivebox") {
                actions.setArchived(route, !route.isArchived)
            }
            .tint(.indigo)
        }
    }

    private var subtitle: String {
        [
            RouteModes.label(route.mode),
            RouteEnvelope.distance(route).map { DistanceFormat.format(meters: $0, units: AppStore.shared.unitSystem) },
            route.description?.nilIfEmpty,
        ].compactMap { $0 }.joined(separator: " · ")
    }
}
