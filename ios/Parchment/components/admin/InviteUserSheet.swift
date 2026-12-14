import ParchmentKit
import SwiftUI

/// Invite user, as `InviteUserForm.vue`: an email and the roles the inviter may grant, `user` preselected.
struct InviteUserSheet: View {
    let roles: [Role]
    let invited: () async -> Void

    @Environment(\.dismiss) private var dismiss
    @State private var email = ""
    @State private var selected: Set<String> = ["user"]
    @State private var sending = false

    private var showsRoles: Bool { roles.contains { $0.id != "user" } }

    var body: some View {
        NavigationStack {
            GroupedForm {
                Section {
                    TextField("settings.users.users.email", text: $email)
                        .keyboardType(.emailAddress)
                        .textContentType(.emailAddress)
                        .textInputAutocapitalization(.never)
                        .autocorrectionDisabled()
                } footer: {
                    if !email.trimmed.isEmpty, !AdminForms.isEmail(email.trimmed) {
                        Text("settings.users.users.emailInvalid").foregroundStyle(.red)
                    }
                }
                if showsRoles {
                    Section("settings.users.roles.title") {
                        ForEach(roles) { role in
                            ChecklistRow(title: role.name, detail: role.description, checked: selected.contains(role.id), locked: false) {
                                if selected.contains(role.id) { selected.remove(role.id) } else { selected.insert(role.id) }
                            }
                        }
                    }
                }
            }
            .disabled(sending)
            .navigationTitle("settings.users.users.invite")
            .navigationBarTitleDisplayMode(.inline)
            .toolbar {
                BarItem(placement: .cancellationAction) { Button("general.cancel") { dismiss() } }
                ToolbarItem(placement: .confirmationAction) {
                    if sending { ProgressView() } else {
                        Button("settings.users.users.inviteAction") { Task { await send() } }
                            .disabled(!AdminForms.isEmail(email.trimmed))
                    }
                }
            }
        }
    }

    private func send() async {
        sending = true
        defer { sending = false }
        let address = email.trimmed
        do {
            try await SettingsBackends.admin.invite(email: address, roles: roles.map(\.id).filter(selected.contains))
            await invited()
            BannerStore.shared.show(t("messages.invitationSent", ["email": address]))
            dismiss()
        } catch {
            BannerStore.shared.error((error as? ApiError)?.message ?? String(localized: "settings.users.users.inviteFailed"))
        }
    }
}
