import ParchmentKit
import SwiftUI

/// The map's ⓘ: opens the credits the tiles need, as the phone's attribution button does. It sits in line with the
/// bottom bar's buttons, or just above the bar when the bar's trailing end is taken.
struct MapCreditsButton: View {
    let credits: [String]
    var aboveBottomBar = false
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
        .padding(.bottom, aboveBottomBar ? 56 : 20)
        .sheet(isPresented: $showing) {
            List(credits, id: \.self) { credit in
                Text(verbatim: credit)
            }
            .navigationTitle(t("attribution.mapData"))
        }
    }
}
