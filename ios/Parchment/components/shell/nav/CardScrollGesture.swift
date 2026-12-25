import SwiftUI
import UIKit

/// Hands vertical drags on a card's or sheet's scrolling content to the card first, as
/// `.presentationContentInteraction(.resizes)` does for sheets: lifting a list grows the card to full before the list
/// scrolls, and pulling a list down from its top shrinks the card. The list's pan waits for this one to fail, so the
/// list never moves while the card does, and every page the card hosts gets it without code of its own.
struct CardScrollGesture: UIGestureRecognizerRepresentable {
    struct Actions {
        /// A touch landed in the card, in a scrolling list or not.
        var touched: (_ inList: Bool) -> Void
        /// Whether a drag starting at this window point is the card's to take (outside the drag handle, above peek).
        var owns: (CGPoint) -> Bool
        var canExpand: () -> Bool
        var canShrink: () -> Bool
        var begin: (_ expanding: Bool) -> Void
        /// Moves the card by a window translation.
        var change: (CGFloat) -> Void
        var end: (_ expanding: Bool, _ velocity: CGFloat) -> Void
    }

    var actions: Actions

    func makeCoordinator(converter: CoordinateSpaceConverter) -> Coordinator { Coordinator() }

    func makeUIGestureRecognizer(context: Context) -> ListPan {
        let pan = ListPan()
        pan.coordinator = context.coordinator
        pan.delegate = context.coordinator
        pan.maximumNumberOfTouches = 1
        return pan
    }

    func updateUIGestureRecognizer(_ recognizer: ListPan, context: Context) {
        context.coordinator.actions = actions
    }

    func handleUIGestureRecognizerAction(_ recognizer: ListPan, context: Context) {
        context.coordinator.handle(recognizer)
    }

    /// A pan that remembers which vertical list the finger landed in.
    final class ListPan: UIPanGestureRecognizer {
        fileprivate weak var coordinator: Coordinator?
        fileprivate weak var list: UIScrollView?

        override func touchesBegan(_ touches: Set<UITouch>, with event: UIEvent) {
            list = touches.first?.view.flatMap(Self.verticalScrollView(containing:))
            coordinator?.actions?.touched(list != nil)
            super.touchesBegan(touches, with: event)
        }

        private static func verticalScrollView(containing view: UIView) -> UIScrollView? {
            var current: UIView? = view
            while let candidate = current {
                if let scroll = candidate as? UIScrollView, scroll.scrollsVertically { return scroll }
                current = candidate.superview
            }
            return nil
        }
    }

    final class Coordinator: NSObject, UIGestureRecognizerDelegate {
        fileprivate var actions: Actions?
        private var expanding = false
        private var from: CGFloat = 0

        fileprivate func handle(_ pan: ListPan) {
            guard let actions else { return }
            let dy = pan.translation(in: nil).y
            switch pan.state {
            case .began:
                from = dy
                actions.begin(expanding)
            case .changed:
                actions.change(dy - from)
            case .ended, .cancelled:
                actions.end(expanding, pan.velocity(in: nil).y)
            default: break
            }
        }

        /// Up from below full lifts the card; down from the list's top lowers it. Anything else is the list's.
        func gestureRecognizerShouldBegin(_ recognizer: UIGestureRecognizer) -> Bool {
            guard let pan = recognizer as? ListPan, let list = pan.list, let actions else { return false }
            let translation = pan.translation(in: nil)
            // A pan can ask before it has moved; its velocity already says which way it's heading.
            let motion = translation == .zero ? pan.velocity(in: nil) : translation
            guard abs(motion.y) > abs(motion.x) else { return false }
            let start = pan.location(in: nil).applying(.init(translationX: -translation.x, y: -translation.y))
            guard actions.owns(start) else { return false }
            if motion.y < 0, actions.canExpand() {
                expanding = true
                return true
            }
            if motion.y > 0, list.isAtTop, actions.canShrink() {
                expanding = false
                return true
            }
            return false
        }

        /// The list, and any strip scrolling inside it, wait to learn whether the card takes the drag.
        func gestureRecognizer(_ recognizer: UIGestureRecognizer, shouldBeRequiredToFailBy other: UIGestureRecognizer) -> Bool {
            isListPan(other, of: recognizer)
        }

        func gestureRecognizer(_ recognizer: UIGestureRecognizer,
                               shouldRecognizeSimultaneouslyWith other: UIGestureRecognizer) -> Bool {
            !isListPan(other, of: recognizer)
        }

        private func isListPan(_ other: UIGestureRecognizer, of recognizer: UIGestureRecognizer) -> Bool {
            guard let list = (recognizer as? ListPan)?.list, let scroll = other.view as? UIScrollView else { return false }
            return other === scroll.panGestureRecognizer && scroll.isDescendant(of: list)
        }
    }
}

private extension UIScrollView {
    var isAtTop: Bool { contentOffset.y <= -adjustedContentInset.top + 1 }

    /// A list or a vertical scroller, not a horizontal strip inside one.
    var scrollsVertically: Bool {
        alwaysBounceVertical || contentSize.height + adjustedContentInset.top + adjustedContentInset.bottom > bounds.height + 1
    }
}
