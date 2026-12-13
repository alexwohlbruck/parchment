import SwiftUI

extension View {
    /// Detents for every sheet in the app, shortest first: lifting a list inside the sheet first grows it to its tallest
    /// detent, and pulling the list down from its top lowers it a detent, as Maps' sheets behave.
    func sheetDetents(_ detents: [PresentationDetent]) -> some View {
        modifier(GrowingSheet(detents: detents, selection: nil))
    }

    func sheetDetents(_ detents: [PresentationDetent], selection: Binding<PresentationDetent>) -> some View {
        modifier(GrowingSheet(detents: detents, selection: selection))
    }
}

/// `.presentationContentInteraction(.resizes)` stays for what it still does, but on iOS 27 a sheet's list scrolls before
/// the sheet grows, so the card's gesture claims those drags and steps the sheet between detents itself.
private struct GrowingSheet: ViewModifier {
    let detents: [PresentationDetent]
    let selection: Binding<PresentationDetent>?
    @State private var own: PresentationDetent?
    @Environment(\.accessibilityReduceMotion) private var reduceMotion

    func body(content: Content) -> some View {
        content
            .presentationDetents(Set(detents), selection: current)
            .presentationContentInteraction(.resizes)
            .gesture(CardScrollGesture(actions: actions))
    }

    private var current: Binding<PresentationDetent> {
        selection ?? Binding(get: { own ?? detents.first ?? .large }, set: { own = $0 })
    }

    private var index: Int { detents.firstIndex(of: current.wrappedValue) ?? 0 }

    private var actions: CardScrollGesture.Actions {
        .init(
            touched: { _ in },
            owns: { _ in detents.count > 1 },
            canExpand: { index < detents.count - 1 },
            canShrink: { index > 0 },
            begin: { expanding in
                let next = SheetStep.next(index: index, count: detents.count, expanding: expanding)
                withAnimation(reduceMotion ? nil : .smooth) { current.wrappedValue = detents[next] }
            },
            change: { _ in },
            end: { _, _ in })
    }
}

/// Where a drag the sheet took from its list leaves it: lifting goes to the tallest detent, pulling down steps one down.
nonisolated enum SheetStep {
    static func next(index: Int, count: Int, expanding: Bool) -> Int {
        guard count > 0 else { return 0 }
        return expanding ? count - 1 : max(0, min(index, count - 1) - 1)
    }
}
