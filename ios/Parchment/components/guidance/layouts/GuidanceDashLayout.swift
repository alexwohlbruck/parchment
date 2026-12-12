import SwiftUI

/// Guidance on the wide layout (`GuidanceDashLayout.vue`): a leading column with the banner on top and the guidance
/// sheet as a floating card at its foot, the speed panel above the card, the map buttons in the bottom trailing
/// corner and the road-name pill centred in the map beside the column.
struct GuidanceDashLayout<Banner: View, Speed: View, Buttons: View, Road: View, Sheet: View>: View {
    @Bindable var panels: GuidancePanels
    @ViewBuilder var banner: Banner
    @ViewBuilder var speed: (_ roomy: Bool) -> Speed
    @ViewBuilder var buttons: (_ roomy: Bool) -> Buttons
    @ViewBuilder var road: Road
    @ViewBuilder var sheet: Sheet

    @State private var dragOffset: CGFloat = 0
    /// The bottom of the banner and its chips in window points: the open card stops short of it.
    @State private var ceiling: CGFloat = 0
    @Environment(\.accessibilityReduceTransparency) private var reduceTransparency
    @Environment(\.accessibilityReduceMotion) private var reduceMotion

    private static var corner: CGFloat { 26 }
    private static var inset: CGFloat { GuidanceDash.inset }
    /// Open, only a drag from the card's top moves it; below that the panel scrolls.
    private static var handleZone: CGFloat { 56 }

    var body: some View {
        GeometryReader { proxy in
            let safe = proxy.safeAreaInsets
            let window = CGSize(width: proxy.size.width + safe.leading + safe.trailing, height: proxy.size.height + safe.top + safe.bottom)
            let width = GuidanceDash.contentWidth(window: window.width, safeLeading: safe.leading)
            let columnTrailing = GuidanceDash.columnWidth(window: window.width) - safe.leading
            let roomy = GuidanceDash.isRoomy(height: window.height)
            ZStack(alignment: .topLeading) {
                Color.clear
                banner
                    .frame(width: width)
                    .onGeometryChange(for: CGFloat.self) { $0.frame(in: .global).maxY } action: { ceiling = $0 }
                    .padding(.leading, Self.inset)
                    .padding(.top, Self.inset)
                VStack(alignment: .leading, spacing: 12) {
                    speed(roomy)
                        .opacity(panels.isPeeking ? 1 : 0)
                        .allowsHitTesting(panels.isPeeking)
                    card(width: width, height: height(window: window.height, safeBottom: safe.bottom))
                }
                .padding(.leading, Self.inset)
                .padding(.bottom, Self.inset)
                .frame(maxHeight: .infinity, alignment: .bottom)
            }
            .overlay(alignment: .bottomTrailing) {
                buttons(roomy).padding([.trailing, .bottom], Self.inset)
            }
            .overlay(alignment: .bottom) {
                road
                    .padding(.leading, columnTrailing)
                    .padding(.bottom, 24)
            }
        }
        .animation(reduceMotion ? nil : .smooth, value: panels.isPeeking)
        .animation(reduceMotion ? nil : .smooth, value: panels.path)
    }

    private func height(window: CGFloat, safeBottom: CGFloat) -> CGFloat {
        guard !panels.isPeeking else { return GuidancePanels.dashPeek }
        let mapPanel = panels.path.contains { [.search, .parking, .docks].contains($0) }
        return GuidanceDash.expandedHeight(window: window, ceiling: ceiling, safeBottom: safeBottom, mapPanel: mapPanel)
    }

    private func card(width: CGFloat, height: CGFloat) -> some View {
        sheet
            .frame(width: width, height: max(GuidancePanels.dashPeek, height - dragOffset), alignment: .top)
            .background { background }
            .clipShape(.rect(cornerRadius: Self.corner, style: .continuous))
            .overlay(alignment: .top) { grabber }
            .shadow(color: .black.opacity(0.12), radius: 16, y: 4)
            .simultaneousGesture(drag)
            .accessibilityElement(children: .contain)
            .accessibilityAction(.escape) { panels.close() }
    }

    @ViewBuilder
    private var background: some View {
        if reduceTransparency {
            Color(uiColor: .systemBackground)
        } else {
            Color.clear.glassEffect(.regular.tint(Color(uiColor: .systemBackground).opacity(0.7)),
                                    in: .rect(cornerRadius: Self.corner, style: .continuous))
        }
    }

    /// The system-style grabber: a tap opens the menu or closes it, as the phone sheet's detents do.
    private var grabber: some View {
        Capsule()
            .fill(.secondary.opacity(0.5))
            .frame(width: 36, height: 5)
            .padding(.top, 6)
            .frame(width: 88, height: 44, alignment: .top)
            .contentShape(.rect)
            .onTapGesture(perform: toggle)
            .accessibilityElement()
            .accessibilityLabel(Text(panels.isPeeking ? "general.expand" : "general.collapse"))
            .accessibilityAddTraits(.isButton)
            .accessibilityAction { toggle() }
    }

    private var drag: some Gesture {
        DragGesture(minimumDistance: 12)
            .onChanged { value in
                guard panels.isPeeking || value.startLocation.y < Self.handleZone else { return }
                guard abs(value.translation.height) > abs(value.translation.width) else { return }
                dragOffset = panels.isPeeking ? min(0, value.translation.height) : max(0, value.translation.height)
            }
            .onEnded { value in
                guard dragOffset != 0 else { return }
                let projected = value.predictedEndTranslation.height
                withAnimation(reduceMotion ? nil : .smooth) {
                    dragOffset = 0
                    if panels.isPeeking, projected < -60 { panels.detent = .medium }
                    if !panels.isPeeking, projected > 60 { panels.close() }
                }
            }
    }

    private func toggle() {
        withAnimation(reduceMotion ? nil : .smooth) {
            if panels.isPeeking { panels.detent = .medium } else { panels.close() }
        }
    }
}
