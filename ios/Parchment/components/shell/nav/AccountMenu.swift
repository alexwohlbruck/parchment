import SwiftUI

/// The account button and its menu, as `AccountDropdown.vue` on the web.
struct AccountMenu: View {
    var size: CGFloat = 40

    @State private var confirmingSignOut = false

    private let auth = AuthStore.shared
    private let router = Router.shared

    var body: some View {
        Menu {
            if let me = auth.me {
                Section {
                    Button { router.push(.settings) } label: {
                        Text(verbatim: me.name)
                        Text(verbatim: me.email)
                        if let avatar = Avatar(image: auth.picture, initials: me.initials, size: 32).rendered() {
                            Image(uiImage: avatar)
                        }
                    }
                }
            }

            Button("settings.title", systemImage: "gear") { router.push(.settings) }

            Section {
                Button("palette.commands.signOut.name", systemImage: "rectangle.portrait.and.arrow.right", role: .destructive) {
                    confirmingSignOut = true
                }
            }
        } label: {
            avatar(size: size)
        }
        .menuOrder(.fixed)
        .accessibilityLabel(Text("settings.account.title"))
        .signOutConfirmation(isPresented: $confirmingSignOut)
    }

    @ViewBuilder
    private func avatar(size: CGFloat) -> some View {
        if let me = auth.me {
            Avatar(image: auth.picture, initials: me.initials, size: size)
        } else {
            Image(systemName: "person.crop.circle.fill")
                .resizable()
                .symbolRenderingMode(.hierarchical)
                .foregroundStyle(.secondary)
                .frame(width: size, height: size)
        }
    }
}
