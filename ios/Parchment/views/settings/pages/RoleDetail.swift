import ParchmentKit
import SwiftUI

/// One role, as `RoleDetail.vue`: its permissions as a checklist and the users who hold it.
struct RoleDetail: View {
    let id: String

    @Environment(\.dismiss) private var dismiss
    @State private var role: RoleRecord?
    @State private var permissions: [AdminPermission] = []
    @State private var loadState = LoadState.loading
    @State private var notFound = false
    @State private var saving = false
    @State private var editing = false
    @State private var deleting = false

    private let auth = AuthStore.shared
    private let service = SettingsBackends.admin

    private var summary: Role? { role.map { Role(id: $0.id, name: $0.name, description: $0.description, isDefault: $0.isDefault) } }
    private var canEdit: Bool { summary.map { AdminAccess.canEdit($0, granted: auth.permissions) } ?? false }
    private var canDelete: Bool { summary.map { AdminAccess.canDelete($0, granted: auth.permissions) } ?? false }

    var body: some View {
        List {
            if let role { content(role) } else if notFound {
                ContentUnavailableView("settings.users.roles.notFound", systemImage: "questionmark.circle").listRowBackground(Color.clear)
            } else {
                LoadStateRow(state: loadState, retry: load)
            }
        }
        .navigationTitle(role.map { Text(verbatim: $0.name) } ?? Text("settings.role-detail.title"))
        .navigationBarTitleDisplayMode(.inline)
        .toolbar {
            if canEdit { ToolbarItem(placement: .primaryAction) { Button("general.edit") { editing = true } } }
        }
        .task(id: id) { await load() }
        .refreshable { await load() }
        .sheet(isPresented: $editing) { RoleEditor(role: role) { await load() } }
        .typeToConfirm(isPresented: $deleting, title: t("settings.users.roles.deleteTitle", ["name": role?.name ?? ""]),
                       message: t("settings.users.roles.deleteDescription", ["count": role?.users.count ?? 0], count: role?.users.count ?? 0),
                       value: id) {
            Task { await delete() }
        }
    }

    @ViewBuilder
    private func content(_ role: RoleRecord) -> some View {
        Section {
            VStack(alignment: .leading, spacing: 4) {
                HStack {
                    Text(verbatim: role.name).font(.title3.weight(.semibold))
                    if role.isDefault { Text("settings.users.roles.system").font(.footnote).foregroundStyle(.secondary) }
                }
                if !role.description.isEmpty { Text(verbatim: role.description).foregroundStyle(.secondary) }
                Text(verbatim: role.id).font(.footnote.monospaced()).foregroundStyle(.tertiary)
            }
            .padding(.vertical, 2)
        }

        Section {
            let held = Set(role.permissions.map(\.id))
            ForEach(permissions) { permission in
                ChecklistRow(title: permission.name, detail: permission.id, monospacedDetail: true,
                             checked: role.id == "admin" || held.contains(permission.id), locked: !canEdit || saving) {
                    Task { await toggle(permission.id, on: !held.contains(permission.id)) }
                }
            }
        } header: {
            Text("settings.users.permissions.title")
        } footer: {
            if role.id == "admin" { Text("settings.users.roles.adminAll") } else if role.isDefault { Text("settings.users.roles.systemLocked") }
        }

        if !role.users.isEmpty {
            Section {
                ForEach(role.users) { user in
                    NavigationLink(value: AppRoute.userDetail(id: user.id)) {
                        HStack(spacing: 12) {
                            RemoteAvatar(url: user.picture.flatMap(URL.init(string:)), initials: String(user.email.prefix(1)).uppercased(), size: 32)
                            VStack(alignment: .leading, spacing: 2) {
                                Text(verbatim: user.fullName.nilIfEmpty ?? user.email)
                                if !user.fullName.isEmpty { Text(verbatim: user.email).font(.footnote).foregroundStyle(.secondary) }
                            }
                        }
                    }
                    .disabled(!auth.permissions.contains(PermissionId.usersRead.rawValue))
                }
            } header: {
                HStack {
                    Text("settings.users.roles.assignedUsers")
                    Spacer()
                    Text(verbatim: "\(role.users.count)")
                }
            }
        }

        if canDelete {
            Section { Button("general.delete", systemImage: "trash", role: .destructive) { deleting = true } }
        }
    }

    private func load() async {
        if role == nil { loadState = .loading }
        do {
            async let detail = service.role(id)
            async let all = service.permissions()
            role = try await detail
            permissions = try await all
            loadState = .loaded
        } catch {
            notFound = (error as? ApiError)?.statusCode == 404
            loadState = .failed
        }
    }

    private func toggle(_ permission: String, on: Bool) async {
        guard let role, canEdit else { return }
        saving = true
        defer { saving = false }
        do {
            try await service.setRolePermissions(id, AdminForms.toggled(role.permissions.map(\.id), permission, on: on))
            self.role = try await service.role(id)
        } catch {
            BannerStore.shared.error(String(localized: "settings.users.roles.saveFailed"))
        }
    }

    private func delete() async {
        do {
            try await service.deleteRole(id)
            BannerStore.shared.show(String(localized: "settings.users.roles.deleted"))
            dismiss()
        } catch {
            BannerStore.shared.error((error as? ApiError)?.message ?? String(localized: "settings.users.roles.deleteFailed"))
        }
    }
}
