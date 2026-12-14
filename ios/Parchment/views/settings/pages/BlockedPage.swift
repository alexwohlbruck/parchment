import ParchmentKit
import SwiftUI

/// `BlockedSection.vue`: everyone this account has blocked, with Unblock.
struct BlockedPage: View {
    private let blocks = BlocksStore.shared

    var body: some View {
        List {
            if blocks.blocks.isEmpty {
                Text("settings.account.blocked.empty").foregroundStyle(.secondary)
            }
            ForEach(blocks.blocks) { block in
                HStack {
                    VStack(alignment: .leading, spacing: 2) {
                        Text(verbatim: block.label)
                        Text(verbatim: AuthorSource.name(block.authorKey)).font(.footnote).foregroundStyle(.secondary)
                    }
                    Spacer()
                    Button("settings.account.blocked.unblock") { unblock(block) }
                        .buttonStyle(.bordered)
                }
            }
        }
        .navigationTitle("settings.account.blocked.title")
        .task { await blocks.refresh() }
    }

    private func unblock(_ block: UserBlock) {
        Task {
            try? await blocks.unblock(block)
            BannerStore.shared.show(t("settings.account.blocked.unblocked", ["name": block.label]))
        }
    }
}
