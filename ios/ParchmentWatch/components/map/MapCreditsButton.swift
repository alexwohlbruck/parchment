import ParchmentKit
import SwiftUI

/// The map's ⓘ: opens the credits the tiles need, as the phone's attribution button does, in line with the bottom bar's
/// buttons.
struct MapCreditsButton: View {
    let credits: [String]
    @State private var showing = false

    var body: some View {
        Button {
            showing = true
        } label: {
            Image(systemName: "info.circle")
        }
        .buttonStyle(.glass)
        .buttonBorderShape(.circle)
        .controlSize(.mini)
        .fixedSize()
        .accessibilityLabel(t("attribution.mapData"))
        .padding(.trailing, 16)
        .padding(.bottom, 20)
        .sheet(isPresented: $showing) {
            List(credits, id: \.self) { credit in
                Text(verbatim: credit)
            }
            .navigationTitle(t("attribution.mapData"))
        }
    }
}
