import ParchmentKit
import SwiftUI

/// A small count after a label, as `CountBadge.vue`.
struct CountBadge: View {
    let count: String

    var body: some View {
        Text(verbatim: count)
            .scaledFont(10, weight: .bold, relativeTo: .caption2, cap: .accessibility2)
            .monospacedDigit()
            .contentTransition(.numericText())
            .animation(.smooth, value: count)
            .foregroundStyle(.secondary)
            .padding(.horizontal, 6)
            .padding(.vertical, 2)
            .background(.primary.opacity(0.05), in: .capsule)
    }
}
