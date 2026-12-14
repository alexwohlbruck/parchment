import ParchmentKit
import SwiftUI

/// Create a role (`RoleForm.vue`), or edit a custom role's name and description.
struct RoleEditor: View {
    /// Nil creates a new role.
    var role: RoleRecord?
    var existingIds: [String] = []
    let saved: () async -> Void

    @Environment(\.dismiss) private var dismiss
    @State private var name = ""
    @State private var description = ""
    @State private var selected: Set<String> = []
    @State private var permissions: [AdminPermission] = []
    @State private var saving = false

    private let service = SettingsBackends.admin
    private var generatedId: String { AdminForms.roleId(from: name) }

    var body: some View {
        NavigationStack {
            GroupedForm {
                Section {
                    TextField("general.name", text: $name)
                    TextField("general.description", text: $description, axis: .vertical).lineLimit(2...4)
                } footer: {
                    if role == nil, !generatedId.isEmpty {
                        VStack(alignment: .leading, spacing: 2) {
                            Text(verbatim: t("settings.users.roles.idPreview", ["id": generatedId])).font(.footnote.monospaced())
                            if AdminForms.isDuplicateRole(name: name, existing: existingIds) {
                                Text("settings.users.roles.duplicate").foregroundStyle(.orange)
                            }
                        }
                    }
                }
                if role == nil {
                    Section("settings.users.permissions.title") {
                        if permissions.isEmpty { ProgressView().frame(maxWidth: .infinity) }
                        ForEach(permissions) { permission in
                            ChecklistRow(title: permission.name, detail: permission.id, monospacedDetail: true,
                                         checked: selected.contains(permission.id), locked: false) {
                                if selected.contains(permission.id) { selected.remove(permission.id) } else { selected.insert(permission.id) }
                            }
                        }
                    }
                }
            }
            .disabled(saving)
            .navigationTitle(role == nil ? "settings.users.roles.create" : "settings.users.roles.editTitle")
            .navigationBarTitleDisplayMode(.inline)
            .toolbar {
                BarItem(placement: .cancellationAction) { Button("general.cancel") { dismiss() } }
                ToolbarItem(placement: .confirmationAction) {
                    if saving { ProgressView() } else {
                        Button(role == nil ? "general.create" : "general.save") { Task { await save() } }
                            .disabled(role == nil ? !AdminForms.canCreateRole(name: name, existing: existingIds) : name.trimmed.isEmpty)
                    }
                }
            }
        }
        .task {
            if let role {
                name = role.name
                description = role.description
            } else {
                permissions = (try? await service.permissions()) ?? []
            }
        }
    }

    private func save() async {
        saving = true
        defer { saving = false }
        do {
            if let role {
                try await service.updateRole(role.id, name: name.trimmed, description: description.trimmed)
                BannerStore.shared.show(String(localized: "settings.users.roles.updated"))
            } else {
                try await service.createRole(NewRole(id: generatedId, name: name.trimmed, description: description.trimmed,
                                                     permissions: permissions.map(\.id).filter(selected.contains)))
                BannerStore.shared.show(String(localized: "settings.users.roles.created"))
            }
            await saved()
            dismiss()
        } catch {
            BannerStore.shared.error((error as? ApiError)?.message ?? String(localized: "settings.users.roles.updateFailed"))
        }
    }
}
