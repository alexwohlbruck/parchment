import SwiftUI

extension View {
    /// Detents for every sheet in the app, shortest first: a list inside the sheet doesn't scroll until the sheet is at its
    /// tallest. Lifting the list raises the sheet a detent (a flick goes all the way), and pulling it down from its top
    /// lowers it a detent, as Maps' sheets and the web's three snap points behave.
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
    @Environment(\.accessibilityReduceTransparency) private var reduceTransparency
    /// The system draws a sheet opaque once it reaches the top of the screen, whichever detent took it there.
    @State private var reachesTop = false

    func body(content: Content) -> some View {
        content
            .scrollContentBackground(.hidden)
            .surfaceBackground()
            .surface(current.wrappedValue == .large || reachesTop || reduceTransparency ? .opaque : .glass)
            .onGeometryChange(for: Bool.self) { $0.frame(in: .global).minY < SheetSurface.opaqueTop } action: { reachesTop = $0 }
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
                step(to: SheetStep.next(index: index, count: detents.count, expanding: expanding))
            },
            change: { _ in },
            end: { expanding, velocity in
                if expanding, SheetStep.isFlick(velocity) { step(to: detents.count - 1) }
            })
    }

    private func step(to next: Int) {
        guard detents.indices.contains(next), next != index else { return }
        withAnimation(reduceMotion ? nil : .smooth) { current.wrappedValue = detents[next] }
    }
}

enum SheetSurface {
    /// A sheet whose top is above this, in window points, is at full height.
    static let opaqueTop: CGFloat = 100
}

/// Where a drag the sheet took from its list leaves it: one detent in the drag's direction, or the tallest for a flick.
nonisolated enum SheetStep {
    /// An upward release faster than this, in points a second, is a flick.
    static let flickSpeed: CGFloat = 1000

    static func next(index: Int, count: Int, expanding: Bool) -> Int {
        guard count > 0 else { return 0 }
        let current = min(max(index, 0), count - 1)
        return expanding ? min(current + 1, count - 1) : max(current - 1, 0)
    }

    /// Window velocities point down, so a flick upward is strongly negative.
    static func isFlick(_ velocity: CGFloat) -> Bool { velocity < -flickSpeed }
}

extension View {
    /// `--sheet peek` lowers a content view to its peek once it has measured itself at half, for screenshots.
    @ViewBuilder
    func lowersToPeekAtLaunch(_ lower: @escaping @MainActor () -> Void) -> some View {
        #if DEBUG
        task {
            guard LaunchOptions.sheet == "peek" else { return }
            try? await Task.sleep(for: .seconds(3))
            lower()
        }
        #else
        self
        #endif
    }
}
