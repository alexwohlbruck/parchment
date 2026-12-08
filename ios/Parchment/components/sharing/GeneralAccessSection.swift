import SwiftUI

/// `GeneralAccessSection.vue`: a shareable collection's public link. The link itself shows as selectable text, which
/// the web only puts in a tooltip.
struct GeneralAccessSection: View {
    let collection: Collection

    @State private var busy = false

    private let sharing = CollectionSharingStore.shared
    private let banners = BannerStore.shared

    var body: some View {
        Section("sharing.generalAccess.title") {
            if collection.isPrivate {
                Text("sharing.generalAccess.privateHint").foregroundStyle(.secondary)
            } else if let link = sharing.publicLink(collection) {
                Label {
                    titled("sharing.generalAccess.anyoneWithLink.title", "sharing.generalAccess.anyoneWithLink.description")
                } icon: {
                    Image(systemName: "globe").foregroundStyle(Theme.primary)
                }
                Text(verbatim: link.absoluteString)
                    .font(.footnote.monospaced())
                    .lineLimit(1)
                    .truncationMode(.middle)
                    .textSelection(.enabled)
                Button("sharing.generalAccess.anyoneWithLink.copyAction", systemImage: "doc.on.doc") {
                    UIPasteboard.general.url = link
                    banners.show(String(localized: "sharing.publicLink.copied"))
                }
                Button("sharing.generalAccess.anyoneWithLink.revokeAction", role: .destructive) { revoke() }
                    .disabled(busy)
            } else {
                Label {
                    titled("sharing.generalAccess.restricted.title", "sharing.generalAccess.restricted.description")
                } icon: {
                    Image(systemName: "lock").foregroundStyle(.secondary)
                }
                Button("sharing.generalAccess.restricted.enableAction", systemImage: "link") { create() }
                    .disabled(busy)
            }
        }
    }

    private func titled(_ title: LocalizedStringKey, _ description: LocalizedStringKey) -> some View {
        VStack(alignment: .leading, spacing: 2) {
            Text(title)
            Text(description).font(.footnote).foregroundStyle(.secondary)
        }
    }

    private func create() {
        busy = true
        Task {
            defer { busy = false }
            do { try await sharing.createLink(collection) } catch { banners.error(String(localized: "sharing.errors.publicLinkFailed")) }
        }
    }

    private func revoke() {
        busy = true
        Task {
            defer { busy = false }
            do { try await sharing.revokeLink(collection) } catch { banners.error(String(localized: "sharing.errors.publicLinkRevokeFailed")) }
        }
    }
}
