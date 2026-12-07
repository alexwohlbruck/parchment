import SwiftUI

/// The glyph the content sheet zooms out of when it opens (00c · Motion), as Maps opens a recent or favourite.
@MainActor @Observable
final class SheetZoom {
    static let shared = SheetZoom()

    var sourceID: String?
}

extension EnvironmentValues {
    @Entry var sheetZoomNamespace: Namespace.ID?
}

extension View {
    /// Marks this view as a zoom source where the dashboard provides a namespace; elsewhere it does nothing.
    func sheetZoomSource(_ id: String) -> some View {
        modifier(SheetZoomSource(id: id))
    }

    /// Zooms the presented sheet out of the marked source, or presents it normally without one or with Reduce Motion.
    func sheetZoomTransition(in namespace: Namespace.ID) -> some View {
        modifier(SheetZoomTransition(namespace: namespace))
    }
}

private struct SheetZoomSource: ViewModifier {
    let id: String
    @Environment(\.sheetZoomNamespace) private var namespace

    func body(content: Content) -> some View {
        if let namespace {
            content.matchedTransitionSource(id: id, in: namespace)
        } else {
            content
        }
    }
}

private struct SheetZoomTransition: ViewModifier {
    let namespace: Namespace.ID
    @Environment(\.accessibilityReduceMotion) private var reduceMotion
    private let zoom = SheetZoom.shared

    func body(content: Content) -> some View {
        Group {
            if let id = zoom.sourceID, !reduceMotion {
                content.navigationTransition(.zoom(sourceID: id, in: namespace))
            } else {
                content
            }
        }
        .onDisappear { zoom.sourceID = nil }
    }
}
