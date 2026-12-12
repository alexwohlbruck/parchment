import Foundation
import ParchmentKit
import WatchKit

/// This watch, as the server and the phone know it.
enum WatchDevice {
    private static let idKey = "watch.deviceId"

    /// Made once and kept, so a new session replaces this watch's old one.
    static var id: String {
        if let id = UserDefaults.standard.string(forKey: idKey) { return id }
        let id = UUID().uuidString
        UserDefaults.standard.set(id, forKey: idKey)
        return id
    }

    static func adopt(_ id: String) {
        UserDefaults.standard.set(id, forKey: idKey)
    }

    static var hello: WatchHello {
        WatchHello(deviceId: id, model: AppInfo.modelIdentifier, appVersion: AppInfo.version, screen: screen)
    }

    static var screen: WatchScreen {
        let device = WKInterfaceDevice.current()
        return WatchScreen(width: device.screenBounds.width, height: device.screenBounds.height, scale: device.screenScale)
    }

    static var screenScale: Double { WKInterfaceDevice.current().screenScale }

    static var reduceMotion: Bool { WKAccessibilityIsReduceMotionEnabled() }

    static func play(_ haptic: WatchHaptic) {
        let type: WKHapticType = switch haptic {
        case .navigationGenericManeuver: .navigationGenericManeuver
        case .navigationLeftTurn: .navigationLeftTurn
        case .navigationRightTurn: .navigationRightTurn
        case .notification: .notification
        case .success: .success
        }
        WKInterfaceDevice.current().play(type)
    }
}
