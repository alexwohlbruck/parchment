import SwiftUI

/// The heading above a section, as `SectionHeader.vue`: `lg` for a page's sections, `sm` for a muted label within
/// one, with an optional count and, when `action` is set, a chevron that opens a fuller view.
struct SectionHeader: View {
    enum Size {
        case sm, lg
    }

    private let title: Text
    private let size: Size
    private let count: String?
    private let action: (() -> Void)?

    init(title: LocalizedStringKey, size: Size = .lg, count: String? = nil, action: (() -> Void)? = nil) {
        self.title = Text(title)
        self.size = size
        self.count = count
        self.action = action
    }

    init(verbatim title: String, size: Size = .lg, count: String? = nil, action: (() -> Void)? = nil) {
        self.title = Text(verbatim: title)
        self.size = size
        self.count = count
        self.action = action
    }

    var body: some View {
        if let action {
            Button(action: action) { label }
                .buttonStyle(.plain)
        } else {
            label
        }
    }

    private var label: some View {
        HStack(spacing: 8) {
            HStack(spacing: 8) {
                title.lineLimit(1)
                if let count { CountBadge(count: count) }
            }
            .accessibilityElement(children: .combine)
            .accessibilityAddTraits(.isHeader)
            Spacer(minLength: 0)
            if action != nil {
                Image(systemName: "chevron.right")
                    .font(.footnote.weight(.semibold))
                    .foregroundStyle(.secondary)
            }
        }
        .font(size == .lg ? .title3.bold() : .subheadline.weight(.semibold))
        .foregroundStyle(size == .lg ? .primary : .secondary)
        .contentShape(.rect)
    }
}
