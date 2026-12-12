import ParchmentKit
import SwiftUI

/// A map the phone drew (E1), asked for when it isn't here yet; nothing at all until it arrives.
struct SnapshotImage: View {
    let request: WatchSnapshotRequest

    @State private var images = ImageStore.shared

    var body: some View {
        Group {
            if let image = images.image(request.key) {
                Image(uiImage: image)
                    .resizable()
                    .scaledToFit()
                    .accessibilityLabel(t("map.title"))
            }
        }
        .onAppear { PhoneLink.shared.requestSnapshot(request) }
    }
}
