import ParchmentKit
import SwiftUI

/// Edit a user, as `UserEditForm.vue`: names and email, all required, and their roles.
struct UserEditor: View {
    let user: AdminUserDetail
    let roles: [Role]
    let saved: () async -> Void

    @Environment(\.dismiss) private var dismiss
    @State private var firstName: String
    @State private var lastName: String
    @State private var email: String
    @State private var selected: Set<String>
    @State private var saving = false

    init(user: AdminUserDetail, roles: [Role], saved: @escaping () async -> Void) {
        self.user = user
        self.roles = roles
        self.saved = saved
        _firstName = State(initialValue: user.firstName ?? "")
        _lastName = State(initialValue: user.lastName ?? "")
        _email = State(initialValue: user.email)
        _selected = State(initialValue: Set(user.roles.map(\.id)))
    }

    var body: some View {
        NavigationStack {
            GroupedForm {
                Section {
                    TextField("onboarding.profile.firstName", text: $firstName).textContentType(.givenName)
                    TextField("onboarding.profile.lastName", text: $lastName).textContentType(.familyName)
                    TextField("settings.users.users.email", text: $email)
                        .keyboardType(.emailAddress)
                        .textInputAutocapitalization(.never)
                        .autocorrectionDisabled()
                } footer: {
                    if let error { Text(LocalizedStringKey(error)).foregroundStyle(.red) }
                }
                Section("settings.users.roles.title") {
                    ForEach(roles) { role in
                        ChecklistRow(title: role.name, detail: role.description, checked: selected.contains(role.id), locked: false) {
                            if selected.contains(role.id) { selected.remove(role.id) } else { selected.insert(role.id) }
                        }
                    }
                }
            }
            .disabled(saving)
            .navigationTitle(Text(verbatim: t("settings.users.users.editTitle", ["name": user.fullName.nilIfEmpty ?? user.email])))
            .navigationBarTitleDisplayMode(.inline)
            .toolbar {
                BarItem(placement: .cancellationAction) { Button("general.cancel") { dismiss() } }
                ToolbarItem(placement: .confirmationAction) {
                    if saving { ProgressView() } else {
                        Button("general.save") { Task { await save() } }
                            .disabled(!AdminForms.canSaveUser(firstName: firstName, lastName: lastName, email: email))
                    }
                }
            }
        }
    }

    /// The first problem worth showing, once the user has typed something.
    private var error: String? {
        if firstName.trimmed.isEmpty || lastName.trimmed.isEmpty { return "settings.integrations.validation.required" }
        if !AdminForms.isEmail(email.trimmed) { return "settings.users.users.emailInvalid" }
        return nil
    }

    private func save() async {
        saving = true
        defer { saving = false }
        do {
            try await SettingsBackends.admin.updateUser(user.id, AdminUserUpdate(
                firstName: firstName.trimmed, lastName: lastName.trimmed, email: email.trimmed,
                roles: roles.map(\.id).filter(selected.contains)))
            await saved()
            BannerStore.shared.show(String(localized: "settings.users.users.updated"))
            dismiss()
        } catch {
            BannerStore.shared.error((error as? ApiError)?.message ?? String(localized: "settings.users.users.updateFailed"))
        }
    }
}
