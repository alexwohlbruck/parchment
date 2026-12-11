import Observation
import UIKit

/// The app's open map windows, which of them is frontmost, and which one runs guidance. Code outside a window's views
/// (links, notifications, intents, CarPlay, menus) acts on the frontmost one.
@MainActor
@Observable
final class WindowRegistry {
    static let shared = WindowRegistry()

    /// Open windows, the most recently frontmost last.
    private(set) var scopes: [WindowScope] = []
    /// The window guidance runs in; nil when nothing is guiding or its window has closed.
    private(set) var guidanceOwner: WindowScope?
    /// Made before any window exists, for the first window to take over.
    @ObservationIgnored private var spare: WindowScope?
    @ObservationIgnored private var observers: [NSObjectProtocol] = []
    @ObservationIgnored private var windows: [ObjectIdentifier: WindowScope] = [:]

    init(notifications: NotificationCenter = .default) {
        observers = [
            notifications.addObserver(forName: UIWindow.didBecomeKeyNotification, object: nil, queue: .main) { [weak self] note in
                nonisolated(unsafe) let object = note.object
                MainActor.assumeIsolated {
                    guard let window = object as? UIWindow else { return }
                    self?.windowBecameKey(window)
                }
            },
            notifications.addObserver(forName: UIScene.didDisconnectNotification, object: nil, queue: .main) { [weak self] note in
                nonisolated(unsafe) let object = note.object
                MainActor.assumeIsolated {
                    guard let scene = object as? UIScene else { return }
                    self?.sceneDisconnected(scene)
                }
            },
        ]
    }

    /// The frontmost window's scope; before any window opens, the one the first window will take.
    var active: WindowScope {
        if let last = scopes.last { return last }
        if let spare { return spare }
        let scope = WindowScope()
        spare = scope
        return scope
    }

    /// A scope for a window that's opening: the spare the app has been using, else a new one.
    func makeScope() -> WindowScope {
        if let spare, !scopes.contains(where: { $0 === spare }) {
            self.spare = nil
            return spare
        }
        return WindowScope()
    }

    /// The window `scope`'s views are in has appeared.
    func attach(_ scope: WindowScope, to window: UIWindow) {
        windows[ObjectIdentifier(window)] = scope
        scope.scene = window.windowScene
        if !scopes.contains(where: { $0 === scope }) {
            scopes.insert(scope, at: window.isKeyWindow || scopes.isEmpty ? scopes.endIndex : 0)
        }
    }

    func activate(_ scope: WindowScope) {
        guard scopes.last !== scope, let index = scopes.firstIndex(where: { $0 === scope }) else { return }
        scopes.append(scopes.remove(at: index))
    }

    func detach(_ scope: WindowScope) {
        scopes.removeAll { $0 === scope }
        windows = windows.filter { $0.value !== scope }
        if guidanceOwner === scope { guidanceOwner = nil }
    }

    func scope(for scene: UIScene) -> WindowScope? {
        scopes.first { $0.scene === scene }
    }

    private func windowBecameKey(_ window: UIWindow) {
        if let scope = windows[ObjectIdentifier(window)] {
            activate(scope)
        } else if let scene = window.windowScene, let scope = scope(for: scene) {
            activate(scope)
        }
    }

    private func sceneDisconnected(_ scene: UIScene) {
        scopes.filter { $0.scene === scene }.forEach(detach)
    }

    /// The Mac's Settings window: never frontmost for the map windows' purposes.
    @ObservationIgnored private(set) lazy var settingsScope = WindowScope(router: .settingsWindow)

    // MARK: Guidance

    /// The window guidance draws in and follows: its owner, else the frontmost.
    var guidanceScope: WindowScope { guidanceOwner ?? active }

    func claimGuidance(for scope: WindowScope) {
        guidanceOwner = scope
    }

    /// Whether guidance is running in a window other than `scope`.
    func guidanceRunsElsewhere(than scope: WindowScope, isGuiding: Bool) -> Bool {
        guard isGuiding, let owner = guidanceOwner else { return false }
        return owner !== scope
    }

    /// Brings a window forward.
    func focus(_ scope: WindowScope) {
        activate(scope)
        guard let session = scope.scene?.session else { return }
        UIApplication.shared.requestSceneSessionActivation(session, userActivity: nil, options: nil)
    }
}
