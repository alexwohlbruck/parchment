import ParchmentKit
import SwiftUI

/// `CanvasDialog.vue` in a sheet: the icon and name, a description and privacy, which editing can switch, with a
/// shareable canvas's public link (`CanvasPrivacySection.vue`).
struct CanvasForm: View {
    let mode: CanvasActions.Form
    let actions: CanvasActions

    @Environment(\.dismiss) private var dismiss
    @State private var name: String
    @State private var description: String
    @State private var look: IconLook
    @State private var scheme: CollectionScheme = .serverKey
    @State private var isSaving = false
    @State private var isPickingIcon = false
    @State private var switchTarget: CollectionScheme?

    private let identity = IdentityStore.shared

    init(mode: CanvasActions.Form, actions: CanvasActions) {
        self.mode = mode
        self.actions = actions
        let metadata: CanvasMetadata? = if case .edit(let canvas) = mode { canvas.metadata } else { nil }
        _name = State(initialValue: metadata?.name ?? "")
        _description = State(initialValue: metadata?.description ?? "")
        _look = State(initialValue: IconLook(icon: metadata?.icon ?? "Map", iconPack: .lucide, color: metadata?.iconColor ?? "iris"))
    }

    private var isCreating: Bool { if case .create = mode { true } else { false } }

    var body: some View {
        NavigationStack {
            GroupedForm {
                Section {
                    HStack(spacing: 12) {
                        Button { isPickingIcon = true } label: { ItemIcon(look: look, size: .md) }
                            .buttonStyle(.plain)
                            .accessibilityLabel(Text("general.icon"))
                        TextField("canvases.dialog.namePlaceholder", text: $name)
                            .submitLabel(.done)
                            .onSubmit { if canSave { save() } }
                    }
                } footer: {
                    Text("canvases.dialog.description")
                }
                Section {
                    TextField("canvases.dialog.descriptionPlaceholder", text: $description, axis: .vertical)
                        .lineLimit(2, reservesSpace: true)
                }
                switch mode {
                case .create:
                    Section("library.privacy.label") {
                        PrivacyPicker(scheme: $scheme, privateAvailable: identity.status == .ready)
                            .listRowInsets(EdgeInsets(top: 8, leading: 8, bottom: 8, trailing: 8))
                    }
                case .edit(let canvas):
                    let current = CanvasesStore.shared.canvas(canvas.id) ?? canvas
                    PrivacySection(scheme: current.scheme, hasIdentity: identity.status == .ready, disabled: isSaving,
                                   onSwitch: { switchTarget = $0 }) {
                        if !current.isPrivate { CanvasLinkRows(canvas: current) }
                    }
                }
            }
            .scrollDismissesKeyboard(.interactively)
            .navigationDestination(isPresented: $isPickingIcon) { IconPicker(look: $look, lucideOnly: true) }
            .navigationTitle(isCreating ? "canvases.dialog.newTitle" : "canvases.dialog.editTitle")
            .navigationBarTitleDisplayMode(.inline)
            .toolbar {
                BarItem(placement: .cancellationAction) {
                    Button("general.cancel", role: .cancel) { dismiss() }
                }
                ToolbarItem(placement: .confirmationAction) {
                    Button(isCreating ? "general.create" : "general.save") { save() }
                        .disabled(!canSave)
                }
            }
        }
        .interactiveDismissDisabled(isSaving)
        .privacySwitchConfirmation(.canvas, target: $switchTarget) { scheme in
            guard case .edit(let canvas) = mode else { return }
            try await CanvasesStore.shared.changeScheme(CanvasesStore.shared.canvas(canvas.id) ?? canvas, to: scheme)
        }
    }

    private var canSave: Bool { !name.trimmingCharacters(in: .whitespaces).isEmpty && !isSaving }

    private func save() {
        let trimmed = description.trimmingCharacters(in: .whitespacesAndNewlines)
        let metadata = CanvasMetadata(name: name.trimmingCharacters(in: .whitespaces), description: trimmed.isEmpty ? nil : trimmed,
                                      icon: look.icon, iconColor: look.color)
        isSaving = true
        Task {
            let saved = switch mode {
            case .create: await actions.save(metadata, scheme: scheme)
            case .edit(let canvas): await actions.save(canvas, metadata)
            }
            isSaving = false
            if saved { dismiss() }
        }
    }
}

/// A shareable canvas's link: create and copy it, or copy and revoke it after a confirmation.
private struct CanvasLinkRows: View {
    let canvas: SavedCanvas

    @State private var busy = false
    @State private var confirmingRevoke = false

    private let store = CanvasesStore.shared
    private let banners = BannerStore.shared

    var body: some View {
        if let link = store.shareLink(canvas) {
            HStack {
                Text(verbatim: link.absoluteString)
                    .font(.footnote.monospaced())
                    .lineLimit(1)
                    .truncationMode(.middle)
                    .textSelection(.enabled)
                Spacer(minLength: 8)
                Button { copy(link) } label: { Image(systemName: "doc.on.doc") }
                    .buttonStyle(.borderless)
                    .accessibilityLabel(Text("canvases.share.copy"))
            }
            Button("canvases.share.revoke", role: .destructive) { confirmingRevoke = true }
                .disabled(busy)
                .confirmationDialog("canvases.share.revokeConfirm.title", isPresented: $confirmingRevoke, titleVisibility: .visible) {
                    Button("canvases.share.revoke", role: .destructive) { revoke() }
                    Button("general.cancel", role: .cancel) {}
                } message: {
                    Text("canvases.share.revokeConfirm.description")
                }
        } else {
            Button("canvases.share.create", systemImage: "link") { create() }
                .disabled(busy)
        }
    }

    private func copy(_ link: URL) {
        UIPasteboard.general.url = link
        banners.show(String(localized: "canvases.share.copied"))
    }

    private func create() {
        busy = true
        Task {
            defer { busy = false }
            do {
                if let link = try await store.createShareLink(canvas) { copy(link) }
            } catch ApiError.status(400, _) {
                banners.error(String(localized: "canvases.share.private"))
            } catch {
                banners.error(String(localized: "canvases.share.createFailed"))
            }
        }
    }

    private func revoke() {
        busy = true
        Task {
            defer { busy = false }
            do { try await store.revokeShareLink(canvas) } catch { banners.error(String(localized: "canvases.share.revokeFailed")) }
        }
    }
}
