import SwiftUI

/// The account's photo and name, each editable, as the web's `AccountPage.vue` `#user` section.
struct ProfileHeader: View {
    @State private var editingName = false

    private let auth = AuthStore.shared

    var body: some View {
        let me = auth.me
        HStack(spacing: 14) {
            AvatarPicker()
            VStack(alignment: .leading, spacing: 2) {
                name
                    .font(.headline)
                Text(verbatim: me?.email ?? "magellan@parchment.app")
                    .font(.subheadline)
                    .foregroundStyle(.secondary)
            }
            .redacted(reason: me == nil ? .placeholder : [])
            Spacer(minLength: 0)
            Button {
                editingName = true
            } label: {
                Label("general.edit", systemImage: "pencil")
                    .labelStyle(.iconOnly)
            }
            .buttonStyle(.borderless)
            .disabled(me == nil)
        }
        .padding(.vertical, 4)
        .sheet(isPresented: $editingName) {
            ProfileNameEditor()
        }
    }

    private var name: Text {
        guard let me = auth.me else { return Text(verbatim: "Ferdinand Magellan") }
        let joined = "\(me.firstName ?? "") \(me.lastName ?? "")".trimmingCharacters(in: .whitespaces)
        return joined.isEmpty ? Text("settings.account.user.setName") : Text(verbatim: joined)
    }
}

/// First and last name in a sheet, saved together.
struct ProfileNameEditor: View {
    @Environment(\.dismiss) private var dismiss
    @State private var firstName = AuthStore.shared.me?.firstName ?? ""
    @State private var lastName = AuthStore.shared.me?.lastName ?? ""
    @State private var saving = false
    @State private var failed = false

    private let auth = AuthStore.shared
    private let service = UserService()

    var body: some View {
        NavigationStack {
            Form {
                TextField("onboarding.profile.firstName", text: $firstName)
                    .textContentType(.givenName)
                TextField("onboarding.profile.lastName", text: $lastName)
                    .textContentType(.familyName)
            }
            .disabled(saving)
            .navigationTitle("settings.account.user.title")
            .navigationBarTitleDisplayMode(.inline)
            .toolbar {
                ToolbarItem(placement: .cancellationAction) {
                    Button("general.cancel") { dismiss() }
                        .disabled(saving)
                }
                ToolbarItem(placement: .confirmationAction) {
                    if saving {
                        ProgressView()
                    } else {
                        Button("general.save", action: save)
                            .disabled(!canSave)
                    }
                }
            }
            .alert("settings.account.user.nameFailed", isPresented: $failed) {}
        }
        .presentationDetents([.medium])
    }

    private var canSave: Bool {
        NameValidation.canSave(first: firstName, last: lastName, savedFirst: auth.me?.firstName, savedLast: auth.me?.lastName)
    }

    private func save() {
        let update = ProfileUpdate(firstName: firstName, lastName: lastName)
        saving = true
        Task {
            defer { saving = false }
            do {
                try await service.updateProfile(firstName: firstName, lastName: lastName)
                auth.updateName(firstName: update.firstName, lastName: update.lastName)
                dismiss()
            } catch {
                failed = true
            }
        }
    }
}
