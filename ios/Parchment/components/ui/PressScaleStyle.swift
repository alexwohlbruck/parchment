import SwiftUI

/// Shrinks a button while it's pressed: 95 % for a floating button, less for a large photo.
struct PressScaleStyle: ButtonStyle {
    var scale = 0.95

    func makeBody(configuration: Configuration) -> some View {
        configuration.label
            .scaleEffect(configuration.isPressed ? scale : 1)
            .animation(.easeOut(duration: 0.2), value: configuration.isPressed)
    }
}
