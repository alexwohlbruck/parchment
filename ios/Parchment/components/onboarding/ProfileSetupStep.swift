import SwiftUI

/// `ProfileSetupStep.vue`: photo, names and username, saved on Continue.
struct ProfileSetupStep: View {
    private enum Field: Hashable { case first, last, alias }
    private enum Availability: Equatable { case idle, checking, available, taken }

    @State private var firstName = ""
    @State private var lastName = ""
    @State private var alias = ""
    @State private var aliasEdited = false
    @State private var availability = Availability.idle
    @State private var firstNameMissing = false
    @State private var aliasError: LocalizedStringKey?
    @State private var loaded = false
    @FocusState private var focus: Field?

    private let auth = AuthStore.shared
    private let identity = IdentityStore.shared
    private let service = UserService()

    var body: some View {
        OnboardingPage(validate: save) {
            OnboardingHeader(title: "onboarding.profile.title", description: "onboarding.profile.description") {
                AvatarPicker()
            }
            VStack(alignment: .leading, spacing: 8) {
                FieldGroup {
                    TextField("onboarding.profile.firstName", text: $firstName, prompt: Text("onboarding.profile.firstNamePlaceholder"))
                        .textContentType(.givenName)
                        .focused($focus, equals: .first)
                        .submitLabel(.next)
                        .onSubmit { focus = .last }
                        .fieldRow()
                    Divider().padding(.leading, 16)
                    TextField("onboarding.profile.lastName", text: $lastName, prompt: Text("onboarding.profile.lastNamePlaceholder"))
                        .textContentType(.familyName)
                        .focused($focus, equals: .last)
                        .submitLabel(.next)
                        .onSubmit { focus = .alias }
                        .fieldRow()
                }
                if firstNameMissing {
                    Text("onboarding.profile.firstName").font(.footnote).foregroundStyle(.red)
                }
            }
            VStack(alignment: .leading, spacing: 8) {
                Text("onboarding.alias.label").font(.subheadline.weight(.semibold))
                FieldGroup {
                    HStack(spacing: 4) {
                        Text(verbatim: "@").foregroundStyle(.secondary)
                        TextField("onboarding.alias.label", text: aliasBinding, prompt: Text("onboarding.alias.placeholder"))
                            .textContentType(.username)
                            .textInputAutocapitalization(.never)
                            .autocorrectionDisabled()
                            .focused($focus, equals: .alias)
                            .submitLabel(.done)
                        status
                    }
                    .fieldRow()
                }
                Text(aliasError ?? "onboarding.alias.hint")
                    .font(.footnote)
                    .foregroundStyle(aliasError == nil ? AnyShapeStyle(.secondary) : AnyShapeStyle(.red))
            }
        }
        .navigationBarTitleDisplayMode(.inline)
        .onAppear(perform: load)
        .onChange(of: OnboardingProfile.autoAlias(firstName: firstName, lastName: lastName)) { _, auto in
            if !aliasEdited { alias = auto }
        }
        .onChange(of: firstName) { firstNameMissing = false }
        .task(id: alias) { await check() }
    }

    private var aliasBinding: Binding<String> {
        Binding { alias } set: {
            aliasEdited = true
            alias = $0
        }
    }

    @ViewBuilder
    private var status: some View {
        switch availability {
        case .checking: ProgressView().controlSize(.small)
        case .available: Image(systemName: "checkmark.circle.fill").foregroundStyle(.green)
        case .taken: Image(systemName: "xmark.circle.fill").foregroundStyle(.red)
        case .idle: EmptyView()
        }
    }

    private func load() {
        guard !loaded, let me = auth.me else { return }
        loaded = true
        firstName = me.firstName ?? ""
        lastName = me.lastName ?? ""
        let current = identity.alias ?? me.alias ?? ""
        aliasEdited = !current.isEmpty
        alias = current.isEmpty ? OnboardingProfile.autoAlias(firstName: firstName, lastName: lastName) : current
    }

    /// Checked as typed, a moment after the last key.
    private func check() async {
        aliasError = nil
        guard Handle.isValidAlias(alias) else { return availability = .idle }
        availability = .checking
        try? await Task.sleep(for: .milliseconds(300))
        guard !Task.isCancelled else { return }
        let available = await identity.isAliasAvailable(alias)
        guard !Task.isCancelled else { return }
        availability = available == false ? .taken : available == true ? .available : .idle
        if available == false { aliasError = "onboarding.alias.aliasTaken" }
    }

    private func save() async -> Bool {
        let first = firstName.trimmingCharacters(in: .whitespacesAndNewlines)
        guard !first.isEmpty else {
            firstNameMissing = true
            focus = .first
            return false
        }
        guard Handle.isValidAlias(alias) else {
            aliasError = "onboarding.alias.validationError"
            return false
        }
        if await identity.isAliasAvailable(alias) == false {
            aliasError = "onboarding.alias.aliasTaken"
            return false
        }
        let picture = auth.me?.picture == nil ? OnboardingProfile.placeholderAvatar(alias: alias) : nil
        do {
            try await service.updateProfile(firstName: first, lastName: lastName, picture: picture)
            auth.updateName(firstName: first, lastName: lastName.trimmingCharacters(in: .whitespacesAndNewlines).nilIfEmpty)
            if let picture { auth.updatePicture(picture, image: nil) }
        } catch {
            return false
        }
        guard alias != identity.alias else { return true }
        do {
            try await identity.updateAlias(alias)
            return true
        } catch {
            aliasError = "onboarding.alias.saveFailed"
            return false
        }
    }
}

/// Text fields stacked in one rounded group, as Apple's setup forms show them.
struct FieldGroup<Content: View>: View {
    @ViewBuilder var content: Content

    var body: some View {
        VStack(alignment: .leading, spacing: 0) { content }
            .background(Color(.tertiarySystemFill), in: .rect(cornerRadius: 12))
    }
}

extension View {
    /// A row of a `FieldGroup`: the touch target's height, inset from the group's edge.
    func fieldRow() -> some View {
        padding(.horizontal, 16).frame(minHeight: 44)
    }
}

private extension String {
    var nilIfEmpty: String? { isEmpty ? nil : self }
}
