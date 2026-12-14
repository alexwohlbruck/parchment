import SwiftUI

/// The account's photo, name and email, centred as iOS shows an account, as the web's `AccountPage.vue` `#user`.
struct ProfileHeader: View {
    private let auth = AuthStore.shared

    var body: some View {
        VStack(spacing: 6) {
            AvatarPicker()
            // The photo button keeps its name while the profile loads; only the text is a placeholder.
            Group {
                name
                    .font(.title2.weight(.semibold))
                    .padding(.top, 4)
                auth.me.map { Text(verbatim: $0.email) } ?? Text.skeleton(words: 2)
                    .foregroundStyle(.secondary)
            }
            .redacted(reason: auth.me == nil ? .placeholder : [])
        }
        .multilineTextAlignment(.center)
        .frame(maxWidth: .infinity)
        .listRowBackground(Color.clear)
    }

    private var name: Text {
        guard let me = auth.me else { return Text.skeleton(words: 2) }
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
            GroupedForm {
                TextField("onboarding.profile.firstName", text: $firstName)
                    .textContentType(.givenName)
                TextField("onboarding.profile.lastName", text: $lastName)
                    .textContentType(.familyName)
            }
            .disabled(saving)
            .navigationTitle("settings.account.user.title")
            .navigationBarTitleDisplayMode(.inline)
            .toolbar {
                BarItem(placement: .cancellationAction) {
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
        .sheetDetents([.medium])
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
