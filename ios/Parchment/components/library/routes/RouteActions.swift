import Observation
import ParchmentKit
import SwiftUI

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
                banners.archived(archived) { [store] in try await store.setArchived(route, $0) }
            } catch {
                banners.error(String(localized: "services.archive.error"))
            }
        }
    }

    /// Makes the link if needed, copies it and confirms; the web copies silently.
    func copyShareLink(_ route: SavedRoute) {
        Task {
            guard let link = await shareLink(route) else { return }
            UIPasteboard.general.url = link
            banners.show(String(localized: "library.routeDetail.linkCopied"))
        }
    }

    /// The existing link, or a new one; nil after showing why it couldn't be made.
    func shareLink(_ route: SavedRoute) async -> URL? {
        if let link = store.shareLink(route) { return link }
        do {
            return try await store.createShareLink(route)
        } catch ApiError.status(400, _) {
            banners.error(String(localized: "library.routeDetail.linkPrivate"))
        } catch {
            banners.error(String(localized: "library.routeDetail.linkCreateFailed"))
        }
        return nil
    }

    func turnOffLink(_ route: SavedRoute) {
        Task {
            do {
                try await store.revokeShareLink(route)
                banners.show(String(localized: "library.routeDetail.linkOff"))
            } catch {
                banners.error(String(localized: "library.routeDetail.linkRevokeFailed"))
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

/// The route menu's items (`RouteCard`): Copy share link for a shareable route, Archive or Unarchive, then Delete.
/// Edit waits for the Route builder. The page adds Turn off link while a link exists.
struct RouteMenuItems: View {
    @Environment(Router.self) private var router
    let route: SavedRoute
    let actions: RouteActions
    var deleteTitle: LocalizedStringKey = "general.delete"
    var onPage = false

    var body: some View {
        if !onPage { OpenInNewWindowButton(route: .routeDetail(id: route.id)) }
        if !route.isUnreadable {
            Button("general.edit", systemImage: "pencil") { router.push(.routeBuilderEdit(id: route.id)) }
        }
        if !route.isPrivate {
            if !onPage {
                Button("library.routeDetail.copyShareLink", systemImage: "link") { actions.copyShareLink(route) }
            } else if route.row["publicToken"]?.stringValue != nil {
                Button("library.routeDetail.turnOffLink", systemImage: "link.badge.plus") { actions.turnOffLink(route) }
            }
        }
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
