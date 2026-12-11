import ParchmentKit
import SwiftUI

/// One permission, as `PermissionDetail.vue`: every role, checked where it grants the permission, toggleable on custom roles.
struct PermissionDetail: View {
    let id: String

    @State private var permission: PermissionRecord?
    @State private var roles: [Role] = []
    @State private var loadState = LoadState.loading
    @State private var notFound = false
    @State private var saving = false

    private let auth = AuthStore.shared
    private let service = SettingsBackends.admin

    var body: some View {
        List {
            if let permission { content(permission) } else if notFound {
                ContentUnavailableView("settings.users.permissions.notFound", systemImage: "questionmark.circle").listRowBackground(Color.clear)
            } else {
                LoadStateRow(state: loadState, retry: load)
            }
        }
        .navigationTitle(permission.map { Text(verbatim: $0.name) } ?? Text("settings.permissions.title"))
        .navigationBarTitleDisplayMode(.inline)
        .task(id: id) { await load() }
        .refreshable { await load() }
    }

    @ViewBuilder
    private func content(_ permission: PermissionRecord) -> some View {
        Section {
            VStack(alignment: .leading, spacing: 4) {
                Text(verbatim: permission.name).font(.title3.weight(.semibold))
                Text(verbatim: permission.id).font(.footnote.monospaced()).foregroundStyle(.secondary).textSelection(.enabled)
            }
            .padding(.vertical, 2)
        }

        Section {
            let granting = Set(permission.roles.map(\.id))
            ForEach(roles) { role in
                ChecklistRow(title: role.name, detail: role.description,
                             badge: role.isDefault ? String(localized: "settings.users.roles.system") : nil,
                             checked: role.id == "admin" || granting.contains(role.id),
                             locked: !AdminAccess.canEdit(role, granted: auth.permissions) || saving) {
                    Task { await toggle(role.id, on: !granting.contains(role.id)) }
                }
                .contextMenu {
                    Button("general.view", systemImage: "arrow.right") { Router.shared.push(.roleDetail(id: role.id)) }
                }
            }
        } header: {
            HStack {
                Text("settings.users.roles.title")
                Spacer()
                Text(verbatim: "\(Set(permission.roles.map(\.id)).count)")
            }
        } footer: {
            Text("settings.users.permissions.rolesHint")
        }
    }

    private func load() async {
        if permission == nil { loadState = .loading }
        do {
            async let detail = service.permission(id)
            async let all = service.roles()
            permission = try await detail
            roles = try await all
            loadState = .loaded
        } catch {
            notFound = (error as? ApiError)?.statusCode == 404
            loadState = .failed
        }
    }

    /// The server takes a role's whole set, so read the role first and change only this permission.
    private func toggle(_ roleId: String, on: Bool) async {
        saving = true
        defer { saving = false }
        do {
            let role = try await service.role(roleId)
            try await service.setRolePermissions(roleId, AdminForms.toggled(role.permissions.map(\.id), id, on: on))
            permission = try await service.permission(id)
        } catch {
            BannerStore.shared.error(String(localized: "settings.users.roles.saveFailed"))
        }
    }
}
