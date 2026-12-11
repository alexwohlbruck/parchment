import ParchmentKit
import SwiftUI

/// `PreviewStepCard.vue`'s street photo: the nearest image to a Route preview step, opening street view on it.
struct StepStreetImage: View {
    @Environment(StreetViewStore.self) private var streetView
    let point: Coordinates

    @State private var preview: StreetImageryPreview?
    @State private var failed = false

    var body: some View {
        ZStack {
            if let preview, !failed, let url = URL(string: preview.thumbUrl) {
                Button {
                    streetView.open(StreetViewRequest(imageId: preview.imageId, position: preview.point))
                } label: {
                    AsyncImage(url: url, transaction: Transaction(animation: .easeOut(duration: 0.3))) { phase in
                        switch phase {
                        case .success(let image): image.resizable().scaledToFill().transition(.opacity)
                        case .failure: Color.clear.onAppear { failed = true }
                        default: Color(.secondarySystemFill)
                        }
                    }
                    .frame(maxWidth: .infinity)
                    .aspectRatio(16 / 9, contentMode: .fit)
                    .clipShape(.rect(cornerRadius: 16, style: .continuous))
                }
                .buttonStyle(PressScaleStyle())
                .accessibilityLabel(t("guidance.preview.streetView"))
            }
        }
        .task(id: StreetViewRules.previewKey(point)) {
            failed = false
            preview = nil
            let answer = await StreetImageryService.shared.preview(at: point)
            if !Task.isCancelled { preview = answer }
        }
    }
}
