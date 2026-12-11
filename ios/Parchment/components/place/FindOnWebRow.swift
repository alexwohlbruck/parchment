import ParchmentKit
import SwiftUI

/// `FindOnWebRow.vue`: asks Ask to look a business up on the web, for places the map doesn't have yet.
struct FindOnWebRow: View {
    @Environment(Router.self) private var router
    let query: String

    var body: some View {
        Button {
            router.push(.ask(AskQuery(question: query, skill: AskText.findOnWebSkill)))
        } label: {
            HStack(spacing: 12) {
                Image(systemName: "globe")
                    .font(.body)
                    .foregroundStyle(Theme.primary)
                    .frame(width: 32, height: 32)
                    .background(Theme.primary.opacity(0.12), in: .circle)
                VStack(alignment: .leading, spacing: 2) {
                    Text(verbatim: t("place.unmapped.findOnWeb", ["query": query]))
                        .font(.body.weight(.medium))
                        .foregroundStyle(.primary)
                    Text("place.unmapped.findOnWebHint")
                        .font(.subheadline)
                        .foregroundStyle(.secondary)
                }
                Spacer(minLength: 0)
            }
            .frame(minHeight: 44)
            .contentShape(.rect)
        }
        .buttonStyle(PressedRowStyle())
    }
}
