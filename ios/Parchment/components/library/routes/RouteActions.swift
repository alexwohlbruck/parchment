import SwiftUI
import Observation

/// What the route menu does, shared by rows and the page: archiving with Undo, and deleting after a confirmation.
@Observable
final class RouteActions {
    var deleting: SavedRoute?
    /// Runs after a delete succeeds, so the page can leave.
    @ObservationIgnored var onDeleted: (SavedRoute) -> Void = { _ in }

    @ObservationIgnored private let store: RoutesStore
    @ObservationIgnored private let banners: BannerStore

    init(store: RoutesStore = .shared, banners: BannerStore = .shared) {
        self.store = store
        self.banners = banners
    }

    func confirmDelete(_ route: SavedRoute) { deleting = route }

    func setArchived(_ route: SavedRoute, _ archived: Bool) {
        Task {
            do {
                try await store.setArchived(route, archived)
                banners.show(String(localized: archived ? "services.archive.archived" : "services.archive.unarchived"),
                             actions: [BannerStore.Action(title: String(localized: "general.undo")) { [store] in
                                 Task { try? await store.setArchived(route, !archived) }
                             }])
            } catch {
                banners.error(String(localized: "services.archive.error"))
            }
        }
    }

    /// No Undo: putting a route back is the Route builder's create.
    func delete(_ route: SavedRoute) {
        Task {
            do {
                try await store.delete(route)
                banners.show(String(localized: "library.routeDetail.deleted"))
                onDeleted(route)
            } catch {
                banners.error(String(localized: "library.routeDetail.deleteFailed"))
            }
        }
    }
}

/// The route menu's items (`RouteCard`): Archive or Unarchive, then Delete. Edit and Copy share link wait for the
/// Route builder and 13h.
struct RouteMenuItems: View {
    let route: SavedRoute
    let actions: RouteActions
    var deleteTitle: LocalizedStringKey = "general.delete"

    var body: some View {
        Button(route.isArchived ? "general.unarchive" : "general.archive",
               systemImage: route.isArchived ? "tray.and.arrow.up" : "archivebox") {
            actions.setArchived(route, !route.isArchived)
        }
        Button(deleteTitle, systemImage: "trash", role: .destructive) { actions.confirmDelete(route) }
    }
}

extension View {
    func routeActions(_ actions: RouteActions) -> some View {
        modifier(RouteActionsModifier(actions: actions))
    }
}

private struct RouteActionsModifier: ViewModifier {
    @Bindable var actions: RouteActions

    func body(content: Content) -> some View {
        content.confirmationDialog(
            t("library.dialog.deleteRoute.title", ["name": actions.deleting.map(RouteEnvelope.title) ?? ""]),
            isPresented: Binding(get: { actions.deleting != nil }, set: { if !$0 { actions.deleting = nil } }),
            titleVisibility: .visible,
            presenting: actions.deleting
        ) { route in
            Button("general.delete", role: .destructive) { actions.delete(route) }
            Button("general.cancel", role: .cancel) {}
        } message: { _ in
            Text("library.dialog.deleteRoute.description")
        }
    }
}
