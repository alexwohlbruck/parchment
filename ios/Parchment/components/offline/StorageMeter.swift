import SwiftUI
import ParchmentKit

/// `StorageMeter.vue`: a 6 pt bar split by what each part of an area takes, with a wrapping legend.
struct StorageMeter: View {
    struct Part: Identifiable, Equatable {
        var id: String
        var label: String
        var bytes: Double
        var hue: PaletteHue
    }

    let parts: [Part]

    private var shown: [Part] { parts.filter { $0.bytes > 0 } }

    var body: some View {
        let total = max(shown.reduce(0) { $0 + $1.bytes }, 1)
        VStack(alignment: .leading, spacing: 6) {
            GeometryReader { proxy in
                let gaps = CGFloat(max(shown.count - 1, 0))
                HStack(spacing: 1) {
                    ForEach(shown) { part in
                        Rectangle()
                            .fill(Color(uiColor: part.hue.shade(500)))
                            .frame(width: max(0, (proxy.size.width - gaps) * part.bytes / total))
                    }
                }
            }
            .frame(height: 6)
            .background(.fill.tertiary)
            .clipShape(.capsule)
            .animation(.smooth, value: shown)
            FlowLayout(spacing: 8) {
                ForEach(shown) { part in
                    HStack(spacing: 6) {
                        Circle().fill(Color(uiColor: part.hue.shade(500))).frame(width: 8, height: 8)
                        Text(verbatim: part.label).foregroundStyle(.secondary)
                        Text(verbatim: FormatBytes.format(part.bytes)).monospacedDigit()
                    }
                    .font(.caption)
                }
            }
        }
        .accessibilityElement(children: .combine)
    }
}
