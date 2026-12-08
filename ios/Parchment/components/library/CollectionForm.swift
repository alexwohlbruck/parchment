import SwiftUI

/// `CollectionForm.vue` in a sheet: name, icon, description and, when creating, privacy.
struct CollectionForm: View {
    let mode: CollectionActions.Form
    let actions: CollectionActions

    @Environment(\.dismiss) private var dismiss
    @State private var name: String
    @State private var description: String
    @State private var look: IconLook
    @State private var scheme: CollectionScheme = .serverKey
    @State private var isSaving = false
    @State private var switchTarget: CollectionScheme?

    private let identity = IdentityStore.shared

    init(mode: CollectionActions.Form, actions: CollectionActions) {
        self.mode = mode
        self.actions = actions
        switch mode {
        case .create:
            _name = State(initialValue: "")
            _description = State(initialValue: "")
            _look = State(initialValue: IconLook(icon: "Bookmark", iconPack: .lucide, color: "cobalt"))
        case .edit(let collection):
            _name = State(initialValue: collection.name ?? "")
            _description = State(initialValue: collection.description ?? "")
            _look = State(initialValue: IconLook(icon: collection.icon ?? "Bookmark", iconPack: collection.iconPack,
                                                 color: collection.iconColor ?? "cobalt"))
        }
    }

    private var isCreating: Bool { if case .create = mode { true } else { false } }

    var body: some View {
        NavigationStack {
            Form {
                Section {
                    TextField("library.form.placeholders.collectionName", text: $name)
                        .submitLabel(.done)
                } header: {
                    Text("general.name")
                } footer: {
                    if isCreating { Text("library.dialog.createCollection.description") }
                }
                Section("general.icon") {
                    NavigationLink {
                        IconPicker(look: $look)
                    } label: {
                        HStack(spacing: 12) {
                            ItemIcon(look: look, size: .sm)
                            Text("general.icon")
                        }
                    }
                }
                Section("general.description") {
                    TextField("library.form.placeholders.collectionDescription", text: $description, axis: .vertical)
                        .lineLimit(3, reservesSpace: true)
                }
                switch mode {
                case .create:
                    Section("library.privacy.label") {
                        PrivacyPicker(scheme: $scheme, privateAvailable: identity.status == .ready)
                            .listRowInsets(EdgeInsets(top: 8, leading: 8, bottom: 8, trailing: 8))
                    }
                case .edit(let collection):
                    PrivacySection(scheme: collection.scheme, hasIdentity: identity.status == .ready, readonly: !collection.isMine,
                                   disabled: isSaving) { switchTarget = $0 }
                }
            }
            .navigationTitle(isCreating ? "library.dialog.createCollection.title" : "library.dialog.editCollection.title")
            .navigationBarTitleDisplayMode(.inline)
            .toolbar {
                ToolbarItem(placement: .cancellationAction) {
                    Button("general.cancel", role: .cancel) { dismiss() }
                }
                ToolbarItem(placement: .confirmationAction) {
                    Button(isCreating ? "general.create" : "general.save") { save() }
                        .disabled(name.trimmingCharacters(in: .whitespaces).isEmpty || isSaving)
                }
            }
        }
        .interactiveDismissDisabled(isSaving)
        .privacySwitchConfirmation(.collection, target: $switchTarget) { scheme in
            guard case .edit(let collection) = mode, let current = CollectionsStore.shared.collection(collection.id) else { return }
            try await CollectionSharingStore.shared.switchPrivacy(current, to: scheme)
        } completed: {
            dismiss()
        }
    }

    private func save() {
        let trimmed = description.trimmingCharacters(in: .whitespacesAndNewlines)
        let metadata = CollectionMetadata(name: name.trimmingCharacters(in: .whitespaces), description: trimmed.isEmpty ? nil : trimmed,
                                          icon: look.icon, iconPack: look.iconPack.rawValue, iconColor: look.color)
        isSaving = true
        Task {
            let saved = switch mode {
            case .create: await actions.save(metadata, scheme: scheme)
            case .edit(let collection): await actions.save(collection, metadata)
            }
            isSaving = false
            if saved { dismiss() }
        }
    }
}

/// `PrivacyPicker.vue`: Shareable or Private, side by side. Private needs the identity on this device.
struct PrivacyPicker: View {
    @Binding var scheme: CollectionScheme
    let privateAvailable: Bool

    var body: some View {
        HStack(spacing: 8) {
            ForEach([CollectionScheme.serverKey, .userE2ee], id: \.self) { option in
                let enabled = option == .serverKey || privateAvailable
                Button { scheme = option } label: {
                    PrivacyOption(scheme: option, selected: scheme == option, enabled: enabled)
                        .frame(maxWidth: .infinity, maxHeight: .infinity, alignment: .topLeading)
                        .padding(12)
                        .background(.fill.quaternary, in: .rect(cornerRadius: 12, style: .continuous))
                        .overlay {
                            RoundedRectangle(cornerRadius: 12, style: .continuous)
                                .strokeBorder(scheme == option ? Theme.primary : .clear, lineWidth: 2)
                        }
                }
                .buttonStyle(.plain)
                .disabled(!enabled)
                .opacity(enabled ? 1 : 0.5)
                .accessibilityAddTraits(scheme == option ? .isSelected : [])
            }
        }
        .fixedSize(horizontal: false, vertical: true)
    }
}

struct PrivacyOption: View {
    let scheme: CollectionScheme
    let selected: Bool
    let enabled: Bool

    var body: some View {
        VStack(alignment: .leading, spacing: 4) {
            Label(title, systemImage: scheme == .serverKey ? "globe" : "lock")
                .font(.subheadline.weight(.semibold))
            Text(enabled || scheme == .serverKey ? description : "library.privacy.needsIdentity")
                .font(.footnote)
                .foregroundStyle(.secondary)
                .fixedSize(horizontal: false, vertical: true)
        }
    }

    private var title: LocalizedStringKey {
        scheme == .serverKey ? "library.privacy.schemes.server-key.title" : "library.privacy.schemes.user-e2ee.title"
    }

    private var description: LocalizedStringKey {
        scheme == .serverKey ? "library.privacy.schemes.server-key.description" : "library.privacy.schemes.user-e2ee.description"
    }
}
