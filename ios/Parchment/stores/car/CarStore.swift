import Foundation
import Observation

/// Whether a car screen shows Parchment (14h). The phone's map reads it to hold 30 fps while the car draws too.
@Observable
final class CarStore {
    static let shared = CarStore()

    static let connectionChanged = Notification.Name("CarStore.connectionChanged")

    private(set) var isConnected = false

    /// A place the Dashboard asked the car app to preview, until the car app opens it.
    private(set) var pendingPreview: CarPlace?

    /// What the Dashboard opens to bring the CarPlay app to the front; the phone ignores it.
    static let link = URL(string: "parchment:///car")!

    func requestPreview(_ place: CarPlace) {
        pendingPreview = place
    }

    func takePendingPreview() -> CarPlace? {
        defer { pendingPreview = nil }
        return pendingPreview
    }

    func setConnected(_ connected: Bool) {
        guard connected != isConnected else { return }
        isConnected = connected
        NotificationCenter.default.post(name: Self.connectionChanged, object: nil)
    }
}
