import SwiftUI

/// A full-screen view still to be built, floating over the map with a way back to it.
struct ImmersivePlaceholder: View {
    let title: LocalizedStringKey
    let route: AppRoute

    @Environment(Router.self) private var router

    var body: some View {
        VStack {
            HStack(alignment: .top, spacing: 12) {
                VStack(alignment: .leading, spacing: 6) {
                    Text(title)
                        .font(.title2.weight(.semibold))
                    ComingSoon(details: route.debugParams)
                }
                Button("general.close", systemImage: "xmark", role: .close) { router.home() }
                    .labelStyle(.iconOnly)
                    .buttonStyle(.glass)
                    .buttonBorderShape(.circle)
                    .controlSize(.large)
            }
            .padding(20)
            .glassEffect(.regular, in: .rect(cornerRadius: 28, style: .continuous))
            .padding(.horizontal, 12)
            Spacer()
        }
    }
}
