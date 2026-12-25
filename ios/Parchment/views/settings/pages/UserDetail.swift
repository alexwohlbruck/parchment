import ParchmentKit
import SwiftUI

/// One user, as `UserDetail.vue`: who they are, their roles and effective permissions, with edit and delete.
struct UserDetail: View {
    let id: String

    @State private var user: AdminUserDetail?
    @State private var roles: [Role] = []
    @State private var loadState = LoadState.loading
    @State private var notFound = false
    @State private var query = ""
    @State private var editing = false
    @State private var deleting = false

    @Environment(\.dismiss) private var dismiss

    private let auth = AuthStore.shared
    private let service = SettingsBackends.admin

    var body: some View {
        GroupedList {
            if let user { content(user) } else if notFound {
                ContentUnavailableView("settings.users.users.notFound", systemImage: "person.crop.circle.badge.questionmark")
                    .listRowBackground(Color.clear)
            } else {
                LoadStateRow(state: loadState, retry: load)
            }
        }
        .navigationTitle(user.map { Text(verbatim: $0.fullName.nilIfEmpty ?? $0.email) } ?? Text("settings.user-detail.title"))
        .navigationBarTitleDisplayMode(.inline)
        .toolbar {
            if user != nil, auth.permissions.contains(PermissionId.usersUpdate.rawValue) {
                BarItem(placement: .primaryAction) { Button("general.edit", systemImage: "pencil") { editing = true } }
            }
        }
        .task(id: id) { await load() }
        .refreshable { await load() }
        .sheet(isPresented: $editing) {
            if let user { UserEditor(user: user, roles: roles) { await load() } }
        }
        .typeToConfirm(isPresented: $deleting,
                       title: t("settings.users.users.deleteTitle",
                                ["name": user?.fullName.nilIfEmpty ?? String(localized: "settings.users.users.thisUser")]),
                       message: String(localized: "settings.users.users.deleteDescription"), value: "delete-user") {
            Task { await delete() }
        }
    }

    @ViewBuilder
    private func content(_ user: AdminUserDetail) -> some View {
        Section {
            HStack(spacing: 14) {
                RemoteAvatar(url: user.picture.flatMap(URL.init(string:)), initials: initials(user), size: 64)
                VStack(alignment: .leading, spacing: 2) {
                    Text(verbatim: user.fullName.nilIfEmpty ?? user.email).font(.title3.weight(.semibold))
                    if !user.fullName.isEmpty { Text(verbatim: user.email).foregroundStyle(.secondary) }
                    if let alias = user.alias { Text(verbatim: "@\(alias)").font(.subheadline).foregroundStyle(.secondary) }
                }
            }
            .padding(.vertical, 4)
        }

        Section {
            LabeledContent("settings.users.detail.id") {
                Text(verbatim: user.id).font(.footnote.monospaced()).textSelection(.enabled)
            }
            LabeledContent("settings.users.detail.created") {
                Text(verbatim: user.createdAt.flatMap(ISODate.parse)?.formatted(date: .long, time: .omitted) ?? "—")
            }
            LabeledContent("settings.users.detail.sessions") { Text(verbatim: "\(user.sessionCount)") }
        }

        Section("settings.users.roles.title") {
            if user.roles.isEmpty {
                Text("settings.users.detail.noRoles").foregroundStyle(.secondary)
            }
            ForEach(user.roles, id: \.id) { role in
                NavigationLink(value: AppRoute.roleDetail(id: role.id)) { Text(verbatim: role.name) }
                    .disabled(!auth.permissions.contains(PermissionId.rolesRead.rawValue))
            }
        }

        Section {
            if user.permissions.isEmpty {
                Text("settings.users.detail.noPermissions").foregroundStyle(.secondary)
            } else {
                TextField("settings.users.detail.filterPermissions", text: $query)
                    .textInputAutocapitalization(.never)
                    .autocorrectionDisabled()
                ForEach(filtered(user.permissions)) { permission in
                    VStack(alignment: .leading, spacing: 2) {
                        Text(verbatim: permission.name)
                        Text(verbatim: permission.id).font(.footnote.monospaced()).foregroundStyle(.secondary)
                    }
                }
            }
        } header: {
            HStack {
                Text("settings.users.detail.permissions")
                Spacer()
                Text(verbatim: t("settings.users.detail.permissionCount", ["count": user.permissions.count], count: user.permissions.count))
            }
        }

        if AdminAccess.canDeleteUser(user.id, me: auth.me?.id, granted: auth.permissions) {
            Section {
                Button("general.delete", systemImage: "trash", role: .destructive) { deleting = true }
            }
        }
    }

    private func filtered(_ permissions: [AdminPermission]) -> [AdminPermission] {
        let q = query.trimmed.lowercased()
        guard !q.isEmpty else { return permissions }
        return permissions.filter { $0.id.lowercased().contains(q) || $0.name.lowercased().contains(q) }
    }

    private func initials(_ user: AdminUserDetail) -> String {
        let letters = [user.firstName, user.lastName].compactMap { $0?.first }
        return letters.isEmpty ? String(user.email.prefix(1)).uppercased() : String(letters).uppercased()
    }

    private func load() async {
        if user == nil { loadState = .loading }
        do {
            async let detail = service.user(id)
            async let allRoles = service.roles()
            user = try await detail
            roles = (try? await allRoles) ?? []
            loadState = .loaded
            #if DEBUG
            if LaunchOptions.settingsSheet == "edit" { await LaunchOptions.settle(); editing = true }
            #endif
        } catch {
            notFound = (error as? ApiError)?.statusCode == 404
            loadState = .failed
        }
    }

    private func delete() async {
        do {
            try await service.deleteUser(id)
            BannerStore.shared.show(String(localized: "settings.users.users.deleted"))
            dismiss()
        } catch {
            BannerStore.shared.error((error as? ApiError)?.message ?? String(localized: "settings.users.users.deleteFailed"))
        }
    }
}
