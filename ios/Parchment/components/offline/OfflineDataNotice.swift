import SwiftUI

/// A muted line saying what came from a saved area rather than the server (`OfflineDataNotice.vue`).
struct OfflineDataNotice: View {
    let text: LocalizedStringKey

    var body: some View {
        InlineNotice(text, systemImage: "icloud.slash")
    }
}
