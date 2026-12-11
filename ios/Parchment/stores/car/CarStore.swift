import Foundation
import Observation

/// Whether a car screen shows Parchment (14h). The phone's map reads it to hold 30 fps while the car draws too.
@Observable
final class CarStore {
    static let shared = CarStore()

    static let connectionChanged = Notification.Name("CarStore.connectionChanged")

    private(set) var isConnected = false

    func setConnected(_ connected: Bool) {
        guard connected != isConnected else { return }
        isConnected = connected
        NotificationCenter.default.post(name: Self.connectionChanged, object: nil)
    }
}
