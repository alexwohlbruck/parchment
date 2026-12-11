import SwiftUI
import ParchmentKit

struct NotFoundView: View {
    @State private var afloat = false

    @Environment(Router.self) private var router

    var body: some View {
        HStack(spacing: 16) {
            Text(verbatim: "⛵")
                .scaledFont(64, relativeTo: .largeTitle)
                .rotationEffect(.degrees(afloat ? 5 : -5))
                .offset(y: afloat ? -10 : 0)
                .animation(.easeInOut(duration: 2.3).repeatForever(), value: afloat)
                .accessibilityHidden(true)

            VStack(alignment: .leading, spacing: 16) {
                VStack(alignment: .leading, spacing: 4) {
                    Text("notFound.title")
                        .font(.largeTitle.weight(.bold))
                    Text("notFound.subtitle")
                        .font(.title3.weight(.semibold))
                    Text("notFound.message")
                        .foregroundStyle(.secondary)
                }
                Button("notFound.action", systemImage: "arrow.left") { router.home() }
                    .buttonStyle(.bordered)
            }
        }
        .padding(24)
        .frame(maxWidth: .infinity, maxHeight: .infinity)
        .background(Color(.systemBackground))
        .onAppear { afloat = true }
    }
}
