import ParchmentKit
import SwiftUI

/// Settings → Users & Roles, as `UsersPage.vue` with `UserTable.vue`: the way to Roles and Permissions, then every user,
/// a page at a time, with invite and delete.
struct UsersPage: View {
    private static let pageSize = 25

    @State private var users: [AdminUser] = []
    @State private var total = 0
    @State private var page = 0
    @State private var loadState = LoadState.loading
    @State private var roles: [Role] = []
    @State private var inviting = false
    @State private var deleting: AdminUser?

    private let auth = AuthStore.shared
    private let service = SettingsBackends.admin
    private var granted: Set<String> { auth.permissions }

    var body: some View {
        GroupedList {
            if granted.contains(PermissionId.rolesRead.rawValue) || granted.contains(PermissionId.permissionsRead.rawValue) {
                Section {
                    if granted.contains(PermissionId.rolesRead.rawValue) {
                        NavigationLink(value: AppRoute.roles) {
                            SettingsItem(title: "settings.users.roles.title", systemImage: "person.badge.shield.checkmark")
                        }
                    }
                    if granted.contains(PermissionId.permissionsRead.rawValue) {
                        NavigationLink(value: AppRoute.permissionsPage) {
                            SettingsItem(title: "settings.users.permissions.title", systemImage: "checkmark.shield")
                        }
                    }
                }
            }

            if granted.contains(PermissionId.usersRead.rawValue) {
                Section("settings.users.users.title") {
                    if users.isEmpty {
                        if loadState == .loaded { Text("settings.users.users.empty").foregroundStyle(.secondary) }
                        else { LoadStateRow(state: loadState) { await reload() } }
                    }
                    ForEach(users) { user in
                        NavigationLink(value: AppRoute.userDetail(id: user.id)) { AdminUserRow(user: user) }
                            .swipeActions {
                                if AdminAccess.canDeleteUser(user.id, me: auth.me?.id, granted: granted) {
                                    Button(role: .destructive) { deleting = user } label: { Label("general.delete", systemImage: "trash") }
                                }
                            }
                            .onAppear { if user.id == users.last?.id { Task { await loadMore() } } }
                    }
                }
            }
        }
        .navigationTitle("settings.users.title")
        .toolbar {
            if granted.contains(PermissionId.usersCreate.rawValue) {
                BarItem(placement: .primaryAction) {
                    Button("settings.users.users.invite", systemImage: "person.badge.plus") { inviting = true }
                }
            }
        }
        .task { await reload() }
        .refreshable { await reload() }
        .sheet(isPresented: $inviting) {
            InviteUserSheet(roles: AdminAccess.grantableRoles(roles, granted: granted, held: heldRoles)) { await reload() }
        }
        .typeToConfirm(isPresented: isDeleting, title: deleteTitle, message: String(localized: "settings.users.users.deleteDescription"),
                       value: "delete-user") {
            if let deleting { Task { await delete(deleting) } }
        }
    }

    /// The roles the signed-in admin holds, from their row in the list.
    private var heldRoles: Set<String> {
        Set(users.first { $0.id == auth.me?.id }?.roles.map(\.id) ?? [])
    }

    private var isDeleting: Binding<Bool> { Binding(get: { deleting != nil }, set: { if !$0 { deleting = nil } }) }

    private var deleteTitle: String {
        let name = deleting.map(\.fullName).flatMap(\.nilIfEmpty) ?? String(localized: "settings.users.users.thisUser")
        return t("settings.users.users.deleteTitle", ["name": name])
    }

    private func reload() async {
        guard granted.contains(PermissionId.usersRead.rawValue) else { return }
        if users.isEmpty { loadState = .loading }
        do {
            async let first = service.users(page: 1, limit: Self.pageSize)
            async let allRoles = service.roles()
            let result = try await first
            users = result.data
            total = result.total
            page = 1
            roles = (try? await allRoles) ?? []
            loadState = .loaded
            #if DEBUG
            if LaunchOptions.settingsSheet == "invite" { await LaunchOptions.settle(); inviting = true }
            #endif
        } catch {
            loadState = users.isEmpty ? .failed : .loaded
        }
    }

    private func loadMore() async {
        guard users.count < total, loadState == .loaded else { return }
        loadState = .loading
        defer { loadState = .loaded }
        guard let next = try? await service.users(page: page + 1, limit: Self.pageSize) else { return }
        page = next.page
        total = next.total
        users += next.data.filter { user in !users.contains { $0.id == user.id } }
    }

    private func delete(_ user: AdminUser) async {
        do {
            try await service.deleteUser(user.id)
            users.removeAll { $0.id == user.id }
            total -= 1
            BannerStore.shared.show(String(localized: "settings.users.users.deleted"))
        } catch {
            BannerStore.shared.error((error as? ApiError)?.message ?? String(localized: "settings.users.users.deleteFailed"))
        }
    }
}

/// A user's row: avatar, name or email, then email, roles and sessions; Invited for those who haven't finished onboarding.
struct AdminUserRow: View {
    let user: AdminUser

    var body: some View {
        HStack(spacing: 12) {
            RemoteAvatar(url: user.picture.flatMap(URL.init(string:)), initials: initials, size: 32)
            VStack(alignment: .leading, spacing: 2) {
                Text(verbatim: user.fullName.nilIfEmpty ?? user.email)
                Text(verbatim: details)
                    .font(.footnote)
                    .foregroundStyle(.secondary)
                    .lineLimit(2)
            }
            Spacer(minLength: 8)
            if user.onboardingCompletedAt == nil {
                Text("settings.users.users.status.invited").font(.footnote).foregroundStyle(.secondary)
            }
        }
    }

    private var initials: String {
        let letters = [user.firstName, user.lastName].compactMap { $0?.first }
        return letters.isEmpty ? String(user.email.prefix(1)).uppercased() : String(letters).uppercased()
    }

    private var details: String {
        var parts: [String] = []
        if !user.fullName.isEmpty { parts.append(user.email) }
        if !user.roles.isEmpty { parts.append(user.roles.map(\.name).joined(separator: ", ")) }
        parts.append(t("settings.users.users.sessions", ["count": user.sessionCount], count: user.sessionCount))
        return parts.joined(separator: " · ")
    }
}
