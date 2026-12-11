import Observation
import ParchmentKit
import SwiftUI

/// What the canvas menu and dialog do (`CanvasCard`, `CanvasDialog`): create and rename in a sheet, archive with
/// Undo, and delete after a confirmation with Undo, which makes it again with its stack.
@Observable
final class CanvasActions {
    enum Form: Identifiable {
        case create
        case edit(SavedCanvas)

        var id: String {
            switch self {
            case .create: "create"
            case .edit(let canvas): canvas.id
            }
        }
    }

    var form: Form?
    var deleting: SavedCanvas?

    @ObservationIgnored private let store: CanvasesStore
    @ObservationIgnored private let banners: BannerStore
    @ObservationIgnored private let router: Router

    init(store: CanvasesStore = .shared, banners: BannerStore = .shared, router: Router = .shared) {
        self.store = store
        self.banners = banners
        self.router = router
    }

    func create() { form = .create }
    func rename(_ canvas: SavedCanvas) { form = .edit(canvas) }
    func confirmDelete(_ canvas: SavedCanvas) { deleting = canvas }

    /// Creates, then opens the new canvas (the editor's placeholder until it exists).
    func save(_ metadata: CanvasMetadata, scheme: CollectionScheme) async -> Bool {
        do {
            let created = try await store.create(metadata, scheme: scheme)
            router.push(.canvasEditor(id: created.id))
            return true
        } catch {
            banners.error(String(localized: "canvases.createFailed"))
            return false
        }
    }

    func save(_ canvas: SavedCanvas, _ metadata: CanvasMetadata) async -> Bool {
        do {
            try await store.rename(canvas, metadata)
            let id = canvas.id, previous = canvas.metadata
            let name = store.canvas(id).map(CanvasEnvelope.title) ?? CanvasEnvelope.title(canvas)
            banners.undoable(t("history.updated", ["name": name]), undone: t("history.changedBack", ["name": name])) { [store] in
                if let current = store.canvas(id) { try await store.rename(current, previous) }
            } redo: { [store] in
                if let current = store.canvas(id) { try await store.rename(current, metadata) }
            }
            return true
        } catch {
            banners.error(String(localized: "canvases.saveFailed"))
            return false
        }
    }

    func setArchived(_ canvas: SavedCanvas, _ archived: Bool) {
        Task {
            do {
                try await store.setArchived(canvas, archived)
                banners.archived(archived) { [store] in try await store.setArchived(canvas, $0) }
            } catch {
                banners.error(String(localized: "services.archive.error"))
            }
        }
    }

    func delete(_ canvas: SavedCanvas) {
        let name = CanvasEnvelope.title(canvas)
        Task {
            do {
                try await store.delete(canvas)
                guard !canvas.undecryptable else { return banners.show(t("history.deleted", ["name": name])) }
                var recreated = canvas
                banners.undoable(t("history.deleted", ["name": name]), undone: t("history.restored", ["name": name])) { [store] in
                    recreated = try await store.create(canvas.metadata, scheme: canvas.scheme, body: canvas.body)
                } redo: { [store] in
                    try await store.delete(recreated)
                }
            } catch {
                banners.error(String(localized: "canvases.deleteFailed"))
            }
        }
    }
}

struct CanvasMenuItems: View {
    let canvas: SavedCanvas
    let actions: CanvasActions

    var body: some View {
        if !canvas.undecryptable {
            Button("canvases.actions.rename", systemImage: "pencil") { actions.rename(canvas) }
        }
        Button(canvas.isArchived ? "general.unarchive" : "general.archive",
               systemImage: canvas.isArchived ? "tray.and.arrow.up" : "archivebox") {
            actions.setArchived(canvas, !canvas.isArchived)
        }
        Divider()
        Button("general.delete", systemImage: "trash", role: .destructive) { actions.confirmDelete(canvas) }
    }
}

extension View {
    func canvasActions(_ actions: CanvasActions) -> some View {
        modifier(CanvasActionsModifier(actions: actions))
    }
}

private struct CanvasActionsModifier: ViewModifier {
    @Bindable var actions: CanvasActions

    func body(content: Content) -> some View {
        content
            .sheet(item: $actions.form) { CanvasForm(mode: $0, actions: actions) }
            .confirmationDialog(
                String(localized: "canvases.delete.title"),
                isPresented: Binding(get: { actions.deleting != nil }, set: { if !$0 { actions.deleting = nil } }),
                titleVisibility: .visible,
                presenting: actions.deleting
            ) { canvas in
                Button("general.delete", role: .destructive) { actions.delete(canvas) }
                Button("general.cancel", role: .cancel) {}
            } message: { canvas in
                Text(verbatim: t("canvases.delete.description", ["name": CanvasEnvelope.title(canvas)]))
            }
    }
}
