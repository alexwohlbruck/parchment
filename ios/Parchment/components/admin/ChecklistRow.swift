import SwiftUI

/// One row of an admin checklist (`AdminChecklist.vue`): the title over a detail, a trailing checkmark, dimmed when locked.
struct ChecklistRow: View {
    let title: String
    var detail: String?
    var monospacedDetail = false
    var badge: String?
    let checked: Bool
    let locked: Bool
    let toggle: () -> Void

    var body: some View {
        Button(action: toggle) {
            HStack {
                VStack(alignment: .leading, spacing: 2) {
                    HStack(spacing: 6) {
                        Text(verbatim: title).foregroundStyle(.primary)
                        if let badge {
                            Text(verbatim: badge).font(.caption).foregroundStyle(.secondary)
                        }
                    }
                    if let detail, !detail.isEmpty {
                        Text(verbatim: detail)
                            .font(monospacedDetail ? .footnote.monospaced() : .footnote)
                            .foregroundStyle(.secondary)
                    }
                }
                Spacer()
                if checked {
                    Image(systemName: "checkmark")
                        .fontWeight(.semibold)
                        .foregroundStyle(locked ? Color.secondary : Theme.primary)
                }
            }
            .contentShape(.rect)
        }
        .disabled(locked)
        .accessibilityAddTraits(checked ? .isSelected : [])
    }
}
