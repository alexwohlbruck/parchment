import ParchmentKit
import SwiftUI

/// `/privacy` and `/terms`: the web's page for the selected server, in the in-app browser.
struct LegalPage: View {
    let path: String

    var body: some View {
        SafariView(url: ServerPreset.webOrigin(for: ServerStore.shared.selected).appending(path: path))
            .ignoresSafeArea()
    }
}
