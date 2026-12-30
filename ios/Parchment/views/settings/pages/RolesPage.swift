import ParchmentKit
import SwiftUI

/// Roles, as `RoleTable.vue`: every role, with create and, for custom roles, delete.
struct RolesPage: View {
    @State private var roles: [Role] = []
    @State private var loadState = LoadState.loading
    @State private var creating = false
    @State private var deleting: Role?

    private let auth = AuthStore.shared
    private let service = SettingsBackends.admin

    var body: some View {
        GroupedList {
            Section {
                if roles.isEmpty { LoadStateRow(state: loadState, retry: load) }
                ForEach(roles) { role in
                    NavigationLink(value: AppRoute.roleDetail(id: role.id)) { RoleRow(role: role) }
                        .swipeActions {
                            if AdminAccess.canDelete(role, granted: auth.permissions) {
                                Button(role: .destructive) { deleting = role } label: { Label("general.delete", systemImage: "trash") }
                            }
                        }
                }
            }
        }
        .navigationTitle("settings.users.roles.title")
        .toolbar {
            if auth.permissions.contains(PermissionId.rolesCreate.rawValue) {
                BarItem(placement: .primaryAction) {
                    Button("settings.users.roles.create", systemImage: "plus") { creating = true }
                }
            }
        }
        .task { await load() }
        .refreshable { await load() }
        .sheet(isPresented: $creating) {
            RoleEditor(existingIds: roles.map(\.id)) { await load() }
        }
        .typeToConfirm(isPresented: Binding(get: { deleting != nil }, set: { if !$0 { deleting = nil } }),
                       title: t("settings.users.roles.deleteTitle", ["name": deleting?.name ?? ""]),
                       message: t("settings.users.roles.deleteDescription", count: 0), value: deleting?.id ?? "") {
            if let deleting { Task { await delete(deleting) } }
        }
    }

    private func load() async {
        if roles.isEmpty { loadState = .loading }
        do {
            roles = try await service.roles()
            loadState = .loaded
            #if DEBUG
            if LaunchOptions.settingsSheet == "create" { await LaunchOptions.settle(); creating = true }
            #endif
        } catch {
            loadState = roles.isEmpty ? .failed : .loaded
        }
    }

    private func delete(_ role: Role) async {
        do {
            try await service.deleteRole(role.id)
            roles.removeAll { $0.id == role.id }
            BannerStore.shared.show(String(localized: "settings.users.roles.deleted"))
        } catch {
            BannerStore.shared.error((error as? ApiError)?.message ?? String(localized: "settings.users.roles.deleteFailed"))
        }
    }
}

/// A role's row: the name and whether it's built in, the description, and the id.
struct RoleRow: View {
    let role: Role

    var body: some View {
        VStack(alignment: .leading, spacing: 2) {
            HStack {
                Text(verbatim: role.name)
                Spacer()
                Text(role.isDefault ? "settings.users.roles.system" : "settings.users.roles.custom")
                    .font(.footnote)
                    .foregroundStyle(.secondary)
            }
            if !role.description.isEmpty {
                Text(verbatim: role.description).font(.footnote).foregroundStyle(.secondary).lineLimit(2)
            }
            Text(verbatim: role.id).font(.caption.monospaced()).foregroundStyle(.tertiary)
        }
    }
}
