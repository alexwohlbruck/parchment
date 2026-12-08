import SwiftUI
import Observation

/// What the collection menu does, shared by rows and the page: editing and creating in a sheet, archiving with
/// Undo, and deleting after a confirmation.
@Observable
final class CollectionActions {
    enum Form: Identifiable {
        case create
        case edit(Collection)

        var id: String {
            switch self {
            case .create: "create"
            case .edit(let collection): collection.id
            }
        }
    }

    var form: Form?
    var deleting: Collection?
    var sharing: Collection?
    /// Runs after a delete succeeds, so a page can leave.
    @ObservationIgnored var onDeleted: (Collection) -> Void = { _ in }
    /// Runs after a collection is created, before the confirmation.
    @ObservationIgnored var onCreated: (Collection) -> Void = { _ in }

    @ObservationIgnored private let store: CollectionsStore
    @ObservationIgnored private let banners: BannerStore
    @ObservationIgnored private let router: Router

    init(store: CollectionsStore = .shared, banners: BannerStore = .shared, router: Router = .shared) {
        self.store = store
        self.banners = banners
        self.router = router
    }

    func create() { form = .create }
    func edit(_ collection: Collection) { form = .edit(collection) }
    func confirmDelete(_ collection: Collection) { deleting = collection }
    func share(_ collection: Collection) { sharing = collection }

    /// Owners, and editors when the owner lets editors share (`editors-can-share`). A locked collection can't be.
    static func canShare(_ collection: Collection) -> Bool {
        guard !collection.locked else { return false }
        return collection.isMine || (collection.role == "editor" && collection["resharingPolicy"]?.stringValue == "editors-can-share")
    }

    func setArchived(_ collection: Collection, _ archived: Bool) {
        Task {
            do {
                try await store.setArchived(collection, archived)
                banners.show(String(localized: archived ? "services.archive.archived" : "services.archive.unarchived"),
                             actions: [BannerStore.Action(title: String(localized: "general.undo")) { [store] in
                                 Task { try? await store.setArchived(collection, !archived) }
                             }])
            } catch {
                banners.error(String(localized: "services.archive.error"))
            }
        }
    }

    func delete(_ collection: Collection) {
        Task {
            do {
                try await store.delete(collection)
                banners.show(String(localized: "services.collections.deleteSuccess"))
                onDeleted(collection)
            } catch {
                banners.error(String(localized: "services.collections.deleteError"))
            }
        }
    }

    /// Creates, then confirms with View and Undo, which deletes it again.
    func save(_ metadata: CollectionMetadata, scheme: CollectionScheme) async -> Bool {
        do {
            let created = try await store.create(metadata, scheme: scheme)
            onCreated(created)
            let name = CollectionDisplay.title(created)
            let view = BannerStore.Action(title: String(localized: "general.view")) { [router] in router.push(.collection(id: created.id)) }
            var current = created
            banners.undoable(t("history.created", ["name": name]), undone: t("history.removed", ["name": name]), extra: [view]) {
                [store] in try await store.delete(current)
            } redo: { [store] in
                current = try await store.create(metadata, scheme: scheme)
            }
            return true
        } catch {
            banners.error(String(localized: "services.collections.createError"))
            return false
        }
    }

    /// Saves the changed fields; Undo puts the old values back.
    func save(_ collection: Collection, _ metadata: CollectionMetadata) async -> Bool {
        let before = CollectionMetadata(name: collection.name, description: collection.description, icon: collection.icon,
                                        iconPack: collection.iconPack.rawValue, iconColor: collection.iconColor)
        do {
            let updated = try await store.update(collection, metadata)
            let name = CollectionDisplay.title(updated)
            var current = updated
            banners.undoable(t("history.updated", ["name": name]), undone: t("history.changedBack", ["name": name])) {
                [store] in current = try await store.update(current, before)
            } redo: { [store] in
                current = try await store.update(current, metadata)
            }
            return true
        } catch {
            banners.error(String(localized: "services.collections.updateError"))
            return false
        }
    }
}

extension View {
    /// The create and edit sheet and the delete confirmation for `actions`.
    func collectionActions(_ actions: CollectionActions) -> some View {
        modifier(CollectionActionsModifier(actions: actions))
    }
}

private struct CollectionActionsModifier: ViewModifier {
    @Bindable var actions: CollectionActions

    func body(content: Content) -> some View {
        content
            .sheet(item: $actions.form) { form in
                CollectionForm(mode: form, actions: actions)
            }
            .sheet(item: $actions.sharing) { collection in
                ShareSheet(collectionId: collection.id)
            }
            .confirmationDialog(
                deleteTitle,
                isPresented: Binding(get: { actions.deleting != nil }, set: { if !$0 { actions.deleting = nil } }),
                titleVisibility: .visible,
                presenting: actions.deleting
            ) { collection in
                Button("general.delete", role: .destructive) { actions.delete(collection) }
                Button("general.cancel", role: .cancel) {}
            } message: { _ in
                Text("library.dialog.deleteCollection.description")
            }
    }

    private var deleteTitle: String {
        let name = actions.deleting.map(CollectionDisplay.title) ?? ""
        return t("library.dialog.deleteCollection.title", ["name": name])
    }
}
