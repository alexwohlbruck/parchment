import SwiftUI

/// `MangroveSignIn.vue`: the accounts Mangrove's signer can sign in with, shown while a review waits on a session.
struct MangroveSignIn: View {
    let waiting: Bool
    let onSignIn: (MangroveProvider) -> Void
    let onCancel: () -> Void

    private static let providers: [(MangroveProvider, String)] = [
        (.osm, "OpenStreetMap"), (.bluesky, "Bluesky"), (.google, "Google"), (.github, "GitHub"),
    ]

    var body: some View {
        VStack(alignment: .leading, spacing: 12) {
            VStack(alignment: .leading, spacing: 2) {
                Text("place.reviews.signIn.title").font(.headline)
                Text("place.reviews.signIn.description").font(.footnote).foregroundStyle(.secondary)
            }
            if waiting {
                HStack(spacing: 8) {
                    ProgressView()
                    Text("place.reviews.signIn.waiting").foregroundStyle(.secondary)
                }
                .frame(minHeight: 44)
            } else {
                VStack(spacing: 8) {
                    ForEach(Self.providers, id: \.0) { provider, name in
                        button(provider) {
                            if provider == .osm {
                                Image("brand-openstreetmap").resizable().scaledToFit().frame(width: 16, height: 16)
                            }
                            Text(verbatim: name)
                        }
                    }
                    button(.passkey) {
                        Image(systemName: "person.badge.key")
                        Text("place.reviews.signIn.passkey")
                    }
                }
            }
            Button("general.cancel", action: onCancel).frame(minHeight: 44)
        }
        .padding(.vertical, 8)
    }

    private func button<Label: View>(_ provider: MangroveProvider, @ViewBuilder label: () -> Label) -> some View {
        Button { onSignIn(provider) } label: {
            HStack(spacing: 6) { label() }
                .lineLimit(1)
                .frame(maxWidth: .infinity, minHeight: 36)
        }
        .buttonStyle(.bordered)
        .tint(.primary)
    }
}
