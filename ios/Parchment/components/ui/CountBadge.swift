import SwiftUI

/// A small count after a label, as `CountBadge.vue`.
struct CountBadge: View {
    let count: String

    var body: some View {
        Text(verbatim: count)
            .font(.system(size: 10, weight: .bold))
            .monospacedDigit()
            .contentTransition(.numericText())
            .animation(.smooth, value: count)
            .foregroundStyle(.secondary)
            .padding(.horizontal, 6)
            .padding(.vertical, 2)
            .background(.primary.opacity(0.05), in: .capsule)
    }
}
