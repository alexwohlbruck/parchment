import SwiftUI

/// One of the place view's tabs: Overview, Reviews, or one a widget adds (`usePlaceTabs.ts`).
struct PlaceTab: Identifiable, Equatable {
    static let overview = "overview"
    static let reviews = "reviews"

    var id: String
    var label: String
    var count: Int?
    /// Lower sorts first among the widgets' tabs.
    var order = 0
}

/// A scrolling row of text tabs with an underline, as the web's linear `TabsList`. A segmented control can't hold
/// a variable number of long labels. Once pinned under the sheet's top, a material fades in behind it.
struct PlaceTabBar: View {
    let tabs: [PlaceTab]
    let selection: String
    let isPinned: Bool
    let onSelect: (String) -> Void

    @Environment(\.displayScale) private var displayScale

    var body: some View {
        ScrollViewReader { proxy in
            ScrollView(.horizontal) {
                HStack(spacing: 20) {
                    ForEach(tabs) { tab in
                        Button { onSelect(tab.id) } label: { label(tab) }
                            .buttonStyle(.plain)
                            .id(tab.id)
                            .accessibilityAddTraits(tab.id == selection ? [.isSelected, .isButton] : .isButton)
                    }
                }
                .padding(.horizontal, 12)
            }
            .scrollIndicators(.hidden)
            .onChange(of: selection, initial: true) { _, id in
                withAnimation(.smooth) { proxy.scrollTo(id, anchor: .center) }
            }
        }
        .padding(.top, 8)
        .overlay(alignment: .bottom) {
            Rectangle().fill(.separator).frame(height: 1 / displayScale)
        }
        .background {
            Rectangle().fill(.regularMaterial)
                .opacity(isPinned ? 1 : 0)
                .animation(.easeOut(duration: 0.2), value: isPinned)
                .ignoresSafeArea(edges: .top)
        }
        .accessibilityElement(children: .contain)
    }

    private func label(_ tab: PlaceTab) -> some View {
        let selected = tab.id == selection
        return HStack(spacing: 6) {
            Text(verbatim: tab.label).lineLimit(1)
            if let count = tab.count { CountBadge(count: count.formatted()) }
        }
        .font(.system(size: 14, weight: .medium))
        .foregroundStyle(selected ? .primary : .secondary)
        .padding(.bottom, 8)
        .frame(minHeight: 36, alignment: .bottom)
        .overlay(alignment: .bottom) {
            Rectangle().fill(selected ? AnyShapeStyle(.tint) : AnyShapeStyle(.clear)).frame(height: 2)
        }
        .contentShape(.rect)
    }
}
