import CarPlay
import UIKit

/// The CarPlay scene beside the phone's window (14h): connects the car app to the interface and window CarPlay hands
/// over, and follows the car's light or dark.
final class CarSceneDelegate: UIResponder, CPTemplateApplicationSceneDelegate {
    private var app: CarApp?
    private var layoutObservation: NSKeyValueObservation?

    func templateApplicationScene(_ templateApplicationScene: CPTemplateApplicationScene,
                                  didConnect interfaceController: CPInterfaceController, to window: CPWindow) {
        let app = CarApp(interface: interfaceController, window: window, dark: templateApplicationScene.contentStyle == .dark)
        self.app = app
        CarStore.shared.setConnected(true)
        layoutObservation = window.observe(\.bounds, options: [.initial, .new]) { [weak app] _, _ in
            Task { @MainActor in app?.layoutChanged() }
        }
        DispatchQueue.main.async { [weak app] in app?.layoutChanged() }
    }

    func templateApplicationScene(_ templateApplicationScene: CPTemplateApplicationScene,
                                  didDisconnect interfaceController: CPInterfaceController, from window: CPWindow) {
        layoutObservation = nil
        app?.disconnect()
        app = nil
        window.rootViewController = nil
        CarStore.shared.setConnected(false)
    }

    func contentStyleDidChange(_ contentStyle: UIUserInterfaceStyle) {
        app?.setDark(contentStyle == .dark)
    }
}
