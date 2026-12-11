import SwiftUI

/// The quiet body of a screen still to be built; `details` adds a line of small secondary text.
struct ComingSoon: View {
    var details: String?

    var body: some View {
        VStack(alignment: .leading, spacing: 4) {
            Text("general.comingSoon")
                .foregroundStyle(.secondary)
            if let details {
                Text(verbatim: details)
                    .font(.caption.monospaced())
                    .foregroundStyle(.tertiary)
                    .textSelection(.enabled)
            }
        }
        .frame(maxWidth: .infinity, alignment: .leading)
    }
}
