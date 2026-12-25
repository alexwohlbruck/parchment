import ParchmentKit
import SwiftUI

/// Permissions, as `PermissionTable.vue`: every permission, each opening the roles that grant it.
struct PermissionsPage: View {
    @State private var permissions: [AdminPermission] = []
    @State private var loadState = LoadState.loading

    var body: some View {
        GroupedList {
            Section {
                if permissions.isEmpty { LoadStateRow(state: loadState, retry: load) }
                ForEach(permissions) { permission in
                    NavigationLink(value: AppRoute.permissionDetail(id: permission.id)) {
                        VStack(alignment: .leading, spacing: 2) {
                            Text(verbatim: permission.name)
                            Text(verbatim: permission.id).font(.footnote.monospaced()).foregroundStyle(.secondary)
                        }
                    }
                }
            }
        }
        .navigationTitle("settings.users.permissions.title")
        .task { await load() }
        .refreshable { await load() }
    }

    private func load() async {
        if permissions.isEmpty { loadState = .loading }
        do {
            permissions = try await SettingsBackends.admin.permissions()
            loadState = .loaded
        } catch {
            loadState = permissions.isEmpty ? .failed : .loaded
        }
    }
}
