import SwiftUI
import UIKit

/// The views the content sheet zooms out of (00c · Motion), as Maps and Photos open an item: the dashboard row the
/// sheet itself grows from, and the row each pushed view grows from inside the sheet.
@MainActor @Observable
final class SheetZoom {
    static var shared: SheetZoom { WindowRegistry.shared.active.sheetZoom }

    /// The dashboard row the content sheet is presented out of.
    var sourceID: String?
    /// Pushed routes and the row each zooms out of, kept while the route is on the stack so back zooms into it again.
    var pushSources: [AppRoute: String] = [:]

    /// Remembers the row `route` opens from, before it is pushed.
    func push(_ route: AppRoute, from id: String) {
        pushSources[route] = id
    }

    @ObservationIgnored private var afterPresenting: [() -> Void] = []

    /// Runs `work` once the content sheet has finished presenting, when its source may leave the screen.
    func afterPresenting(_ work: @escaping () -> Void) {
        afterPresenting.append(work)
    }

    @ObservationIgnored private var onPresentationStart: [() -> Void] = []

    /// Runs `work` as the content sheet's presentation begins, once the zoom has taken its source's frame.
    func whenPresenting(_ work: @escaping () -> Void) {
        onPresentationStart.append(work)
    }

    fileprivate func willPresent() {
        let work = onPresentationStart
        onPresentationStart = []
        for item in work { item() }
    }

    fileprivate func didPresent() {
        let work = afterPresenting
        afterPresenting = []
        for item in work { item() }
    }

    /// Forgets rows whose routes have left the stack.
    func keep(_ stack: [AppRoute]) {
        pushSources = pushSources.filter { stack.contains($0.key) }
    }
}

extension EnvironmentValues {
    @Entry var sheetZoomNamespace: Namespace.ID?
    @Entry var pushZoomNamespace: Namespace.ID?
}

extension View {
    /// Marks this view as a zoom source where the dashboard provides a namespace; elsewhere it does nothing.
    func sheetZoomSource(_ id: String) -> some View {
        modifier(ZoomSource(id: id, keyPath: \.sheetZoomNamespace))
    }

    /// Zooms the presented sheet out of the marked source, or presents it normally without one or with Reduce Motion.
    func sheetZoomTransition(in namespace: Namespace.ID) -> some View {
        modifier(SheetZoomTransition(namespace: namespace))
    }

    /// Marks a row inside the content sheet as the source of the view it pushes.
    func pushZoomSource(_ id: String) -> some View {
        modifier(ZoomSource(id: id, keyPath: \.pushZoomNamespace))
    }

    /// Zooms a pushed view out of the row that opened it, or pushes it normally without one or with Reduce Motion.
    func pushZoomTransition(for route: AppRoute, in namespace: Namespace.ID) -> some View {
        modifier(PushZoomTransition(route: route, namespace: namespace))
    }

    /// Zooms out of `sourceID`, or keeps the system transition with Reduce Motion, which falls back to a fade.
    @ViewBuilder
    func zoomTransition(sourceID: some Hashable, in namespace: Namespace.ID, reduceMotion: Bool) -> some View {
        if reduceMotion {
            self
        } else {
            navigationTransition(.zoom(sourceID: sourceID, in: namespace))
        }
    }
}

private struct ZoomSource: ViewModifier {
    let id: String
    let keyPath: KeyPath<EnvironmentValues, Namespace.ID?>
    @Environment(\.self) private var environment

    func body(content: Content) -> some View {
        if let namespace = environment[keyPath: keyPath], !id.isEmpty {
            content.matchedTransitionSource(id: id, in: namespace)
        } else {
            content
        }
    }
}

private struct SheetZoomTransition: ViewModifier {
    let namespace: Namespace.ID
    @Environment(\.accessibilityReduceMotion) private var reduceMotion
    @Environment(SheetZoom.self) private var zoom

    func body(content: Content) -> some View {
        Group {
            if let id = zoom.sourceID {
                content.zoomTransition(sourceID: id, in: namespace, reduceMotion: reduceMotion)
            } else {
                content
            }
        }
        .background(PresentationObserver(onWillAppear: zoom.willPresent, onDidAppear: zoom.didPresent))
        .onDisappear { zoom.sourceID = nil }
    }
}

private struct PushZoomTransition: ViewModifier {
    @Environment(SheetZoom.self) private var zoom
    let route: AppRoute
    let namespace: Namespace.ID
    @Environment(\.accessibilityReduceMotion) private var reduceMotion

    func body(content: Content) -> some View {
        if let id = zoom.pushSources[route] {
            content.zoomTransition(sourceID: id, in: namespace, reduceMotion: reduceMotion)
        } else {
            content
        }
    }
}

/// UIKit forwards `viewDidAppear` to a presented controller's children only when its presentation has finished, which
/// SwiftUI doesn't report.
private struct PresentationObserver: UIViewControllerRepresentable {
    let onWillAppear: () -> Void
    let onDidAppear: () -> Void

    func makeUIViewController(context: Context) -> Controller { Controller(onWillAppear: onWillAppear, onDidAppear: onDidAppear) }
    func updateUIViewController(_ controller: Controller, context: Context) {
        controller.onWillAppear = onWillAppear
        controller.onDidAppear = onDidAppear
    }

    final class Controller: UIViewController {
        var onWillAppear: () -> Void
        var onDidAppear: () -> Void

        init(onWillAppear: @escaping () -> Void, onDidAppear: @escaping () -> Void) {
            self.onWillAppear = onWillAppear
            self.onDidAppear = onDidAppear
            super.init(nibName: nil, bundle: nil)
        }

        required init?(coder: NSCoder) { nil }

        override func loadView() {
            view = UIView()
            view.isUserInteractionEnabled = false
        }

        override func viewWillAppear(_ animated: Bool) {
            super.viewWillAppear(animated)
            onWillAppear()
        }

        override func viewDidAppear(_ animated: Bool) {
            super.viewDidAppear(animated)
            onDidAppear()
        }
    }
}
