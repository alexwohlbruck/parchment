import ParchmentKit
import SwiftUI

/// New API key, as `CreateAccessTokenDialog.vue`: name, scopes, lifetime and, for some, no rate limit; then the secret once.
struct AccessTokenCreator: View {
    let canMakeUnlimited: Bool
    let created: () async -> Void

    @Environment(\.dismiss) private var dismiss
    @State private var name = ""
    @State private var scopes = Set(AccessTokenScopes.defaults)
    @State private var lifetime = AccessTokenScopes.defaultLifetime
    @State private var unlimited = false
    @State private var submitting = false
    @State private var secret: String?

    private let service = SettingsBackends.tokens

    var body: some View {
        NavigationStack {
            Group {
                if let secret { result(secret) } else { form }
            }
            .navigationBarTitleDisplayMode(.inline)
        }
        .interactiveDismissDisabled(submitting)
    }

    private var form: some View {
        GroupedForm {
            Section {
                TextField("settings.auth.tokens.dialog.namePlaceholder", text: $name)
                    .onChange(of: name) { if name.count > 60 { name = String(name.prefix(60)) } }
            } header: {
                Text("settings.auth.tokens.dialog.name")
            }

            Section("settings.auth.tokens.dialog.scopes") {
                ForEach(AccessTokenScopes.all, id: \.self) { scope in
                    ChecklistRow(title: t("settings.auth.scopes.\(scope).title"), detail: t("settings.auth.scopes.\(scope).description"),
                                 checked: scopes.contains(scope), locked: false) {
                        if scopes.contains(scope) { scopes.remove(scope) } else { scopes.insert(scope) }
                    }
                }
            }

            Section {
                Picker("settings.auth.tokens.dialog.lifetime", selection: $lifetime) {
                    ForEach(AccessTokenScopes.lifetimes, id: \.self) { days in
                        Text(verbatim: t("settings.auth.tokens.dialog.lifetimes.\(days.map(String.init) ?? "never")")).tag(days)
                    }
                }
                if canMakeUnlimited {
                    Toggle("settings.auth.tokens.dialog.unlimited", isOn: $unlimited)
                }
            }
        }
        .disabled(submitting)
        .navigationTitle("settings.auth.tokens.dialog.title")
        .toolbar {
            BarItem(placement: .cancellationAction) {
                Button("general.cancel") { dismiss() }
            }
            ToolbarItem(placement: .confirmationAction) {
                if submitting {
                    ProgressView()
                } else {
                    Button("settings.auth.tokens.dialog.submit") { Task { await submit() } }
                        .disabled(!AccessTokenFormat.canSubmit(name: name, scopes: scopes))
                }
            }
        }
    }

    private func result(_ secret: String) -> some View {
        GroupedForm {
            Section {
                Text(verbatim: secret)
                    .font(.body.monospaced())
                    .textSelection(.enabled)
                Button("settings.auth.tokens.dialog.copy", systemImage: "doc.on.doc") {
                    UIPasteboard.general.string = secret
                    BannerStore.shared.show(String(localized: "settings.auth.tokens.dialog.copied"), systemImage: "doc.on.doc.fill")
                }
            } footer: {
                Text("settings.auth.tokens.dialog.createdDescription")
            }
        }
        .navigationTitle("settings.auth.tokens.dialog.createdTitle")
        .toolbar {
            ToolbarItem(placement: .confirmationAction) {
                Button("general.done") { dismiss() }
            }
        }
    }

    private func submit() async {
        submitting = true
        defer { submitting = false }
        do {
            let token = try await service.create(AccessTokenCreate(
                name: name.trimmed, scopes: AccessTokenScopes.all.filter(scopes.contains), expiresInDays: lifetime, unlimited: unlimited))
            secret = token.secret
            await created()
        } catch {
            BannerStore.shared.error(String(localized: "settings.auth.tokens.dialog.failed"))
        }
    }
}
