import ParchmentKit
import SwiftUI

/// `AddFriendDialog.vue`: look a handle up on any Parchment server, then send a signed invitation.
struct AddFriendSheet: View {
    @Environment(\.dismiss) private var dismiss
    @State private var handle = ""
    @State private var found: RemoteUserInfo?
    @State private var error: String?
    @State private var searching = false
    @State private var sending = false
    @State private var sent = false
    @FocusState private var focused: Bool

    private let friends = FriendsStore.shared
    private let identity = IdentityStore.shared

    private var trimmed: String { handle.trimmingCharacters(in: .whitespacesAndNewlines) }
    private var ownDomain: String { identity.handle.map(Handle.domain) ?? "" }
    /// The web's `username@<own domain>`.
    private var placeholder: String { "username@" + (ownDomain.isEmpty ? "server.com" : ownDomain) }

    var body: some View {
        NavigationStack {
            Form {
                Section {
                    HStack {
                        TextField("friends.addDialog.handleLabel", text: $handle,
                                  prompt: Text(verbatim: placeholder))
                            .keyboardType(.emailAddress)
                            .textInputAutocapitalization(.never)
                            .autocorrectionDisabled()
                            .textContentType(.username)
                            .focused($focused)
                            .submitLabel(.search)
                            .onSubmit(search)
                            .onChange(of: handle) { found = nil; error = nil }
                        if searching {
                            ProgressView()
                        } else {
                            Button("general.search", systemImage: "magnifyingglass", action: search)
                                .labelStyle(.iconOnly)
                                .disabled(!HandleInput.isValid(trimmed))
                        }
                    }
                    .disabled(sent)
                } header: {
                    Text("friends.addDialog.description")
                        .textCase(nil)
                } footer: {
                    if let error {
                        Text(verbatim: error).foregroundStyle(.red)
                    } else {
                        Text("friends.addDialog.formatHint")
                    }
                }
                if let found {
                    Section {
                        HStack(spacing: 12) {
                            HandleRow(handle: found.handle, isRemote: Handle.isRemote(found.handle, ourDomain: ownDomain))
                            Spacer(minLength: 8)
                            if sent {
                                Label("friends.addDialog.invitationSent", systemImage: "checkmark.circle.fill")
                                    .labelStyle(.iconOnly)
                                    .foregroundStyle(.green)
                                    .font(.title3)
                            } else {
                                Button("friends.sendInvite") { send(found.handle) }
                                    .buttonStyle(.borderedProminent)
                                    .disabled(sending)
                            }
                        }
                    } footer: {
                        if sent { Text("friends.addDialog.invitationSent") }
                    }
                }
            }
            .navigationTitle("friends.addDialog.title")
            .navigationBarTitleDisplayMode(.inline)
            .toolbar {
                ToolbarItem(placement: .cancellationAction) {
                    if sent {
                        Button(role: .confirm) { dismiss() }
                    } else {
                        Button(role: .cancel) { dismiss() }
                    }
                }
            }
            .onAppear { focused = true }
            #if DEBUG
            .onAppear {
                guard LaunchOptions.friendsFixture else { return }
                handle = FriendsFixture.resolved.handle
                found = FriendsFixture.resolved
            }
            #endif
        }
    }

    private func search() {
        let query = trimmed
        guard HandleInput.isValid(query), !searching else { return }
        searching = true
        Task {
            defer { searching = false }
            switch await friends.resolve(query) {
            case .success(let info): found = info
            case .failure(.notFound): error = t("friends.addDialog.userNotFound")
            case .failure(.failed): error = t("friends.addDialog.lookupFailed")
            }
        }
    }

    private func send(_ target: String) {
        sending = true
        Task {
            defer { sending = false }
            do {
                try await friends.invite(target)
                sent = true
                try? await Task.sleep(for: .seconds(1.5))
                dismiss()
            } catch {
                self.error = (error as? ApiError)?.message ?? t("friends.addDialog.sendFailed")
            }
        }
    }
}

/// `FriendHandleRow.vue`: the alias's initials, the alias over `@domain`, and a mark for another server.
struct HandleRow: View {
    let handle: String
    var isRemote = false

    var body: some View {
        HStack(spacing: 12) {
            Avatar(image: nil, initials: Friendship.initials(Handle.alias(of: handle)), size: 36)
            VStack(alignment: .leading, spacing: 1) {
                HStack(spacing: 4) {
                    Text(verbatim: Handle.alias(of: handle)).lineLimit(1)
                    if isRemote {
                        Image(systemName: "arrow.up.right.square").font(.caption).foregroundStyle(.secondary)
                    }
                }
                Text(verbatim: "@\(Handle.domain(of: handle))")
                    .font(.footnote)
                    .foregroundStyle(.secondary)
                    .lineLimit(1)
            }
        }
        .accessibilityElement(children: .combine)
    }
}
