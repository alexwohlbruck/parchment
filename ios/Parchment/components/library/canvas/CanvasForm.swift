import SwiftUI

/// `CanvasDialog.vue` in a sheet: the icon and name, a description and, when creating, privacy. Editing shows the
/// scheme read-only until 13g.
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
            Form {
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
                Section("library.privacy.label") {
                    switch mode {
                    case .create:
                        PrivacyPicker(scheme: $scheme, privateAvailable: identity.status == .ready)
                            .listRowInsets(EdgeInsets(top: 8, leading: 8, bottom: 8, trailing: 8))
                    case .edit(let canvas):
                        PrivacyOption(scheme: canvas.scheme, selected: true, enabled: true)
                    }
                }
            }
            .scrollDismissesKeyboard(.interactively)
            .navigationDestination(isPresented: $isPickingIcon) { IconPicker(look: $look, lucideOnly: true) }
            .navigationTitle(isCreating ? "canvases.dialog.newTitle" : "canvases.dialog.editTitle")
            .navigationBarTitleDisplayMode(.inline)
            .toolbar {
                ToolbarItem(placement: .cancellationAction) {
                    Button("general.cancel", role: .cancel) { dismiss() }
                }
                ToolbarItem(placement: .confirmationAction) {
                    Button(isCreating ? "general.create" : "general.save") { save() }
                        .disabled(!canSave)
                }
            }
        }
        .interactiveDismissDisabled(isSaving)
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
