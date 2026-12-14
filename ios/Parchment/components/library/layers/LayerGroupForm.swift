import SwiftUI

/// `LayerGroupForm.vue` in a sheet: the name, a Lucide icon and whether it shows in the layers sheet. A default
/// group can only change the last.
struct LayerGroupForm: View {
    let mode: LayerActions.GroupForm
    let edits: LayerEditsStore

    @Environment(\.dismiss) private var dismiss
    @State private var name: String
    @State private var look: IconLook
    @State private var visible: Bool
    @State private var isSaving = false

    init(mode: LayerActions.GroupForm, edits: LayerEditsStore) {
        self.mode = mode
        self.edits = edits
        let group: LayerGroup? = if case .edit(let group) = mode { group } else { nil }
        _name = State(initialValue: group?.name ?? "")
        _look = State(initialValue: IconLook(icon: group?.icon ?? "Layers", iconPack: .lucide, color: "cobalt"))
        _visible = State(initialValue: group?.showInLayerSelector ?? true)
    }

    private var editable: Bool { if case .edit(let group) = mode { group.isCustom } else { true } }

    var body: some View {
        NavigationStack {
            GroupedForm {
                Section("layers.groups.fields.name") {
                    TextField("layers.groups.fields.namePlaceholder", text: $name)
                        .submitLabel(.done)
                        .disabled(!editable)
                }
                Section("layers.groups.fields.icon") {
                    NavigationLink {
                        IconPicker(look: $look, showsColors: false, lucideOnly: true)
                    } label: {
                        HStack(spacing: 12) {
                            ItemIcon(look: look, size: .sm, variant: .ghost)
                            Text("layers.groups.fields.iconPlaceholder")
                        }
                    }
                    .disabled(!editable)
                }
                Section {
                    Toggle("layers.groups.fields.visible", isOn: $visible)
                }
            }
            .navigationTitle(isCreating ? "layers.groups.create" : "layers.groups.edit")
            .navigationBarTitleDisplayMode(.inline)
            .toolbar {
                BarItem(placement: .cancellationAction) {
                    Button("general.cancel", role: .cancel) { dismiss() }
                }
                ToolbarItem(placement: .confirmationAction) {
                    Button("general.save") { save() }
                        .disabled(name.trimmingCharacters(in: .whitespaces).isEmpty || isSaving)
                }
            }
        }
        .interactiveDismissDisabled(isSaving)
    }

    private var isCreating: Bool { if case .create = mode { true } else { false } }

    private func save() {
        let draft = LayerEditsStore.GroupDraft(name: name.trimmingCharacters(in: .whitespaces), icon: look.icon, visible: visible)
        isSaving = true
        Task {
            let saved = switch mode {
            case .create: await edits.createGroup(draft)
            case .edit(let group): await edits.updateGroup(group, draft)
            }
            isSaving = false
            if saved { dismiss() }
        }
    }
}
