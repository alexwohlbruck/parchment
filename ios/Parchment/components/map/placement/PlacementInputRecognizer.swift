import UIKit

/// Reports what kind of input touched the map, so placing can follow it (`PlacementMode.for`), and never recognizes.
final class PlacementInputRecognizer: UIGestureRecognizer {
    var onInput: ((PlacementMode.Input) -> Void)?

    override init(target: Any?, action: Selector?) {
        super.init(target: target, action: action)
        cancelsTouchesInView = false
        delaysTouchesBegan = false
        delaysTouchesEnded = false
    }

    convenience init() { self.init(target: nil, action: nil) }

    override func touchesBegan(_ touches: Set<UITouch>, with event: UIEvent) {
        #if DEBUG
        if let forced = LaunchOptions.placementInput {
            onInput?(forced)
            state = .failed
            return
        }
        #endif
        if let touch = touches.first {
            switch touch.type {
            case .direct: onInput?(.touch)
            case .pencil: onInput?(.pencil)
            case .indirectPointer: onInput?(.pointer)
            default: break
            }
        }
        state = .failed
    }
}
