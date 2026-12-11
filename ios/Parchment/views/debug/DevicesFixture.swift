#if DEBUG
import Foundation
import ParchmentKit

/// This iPhone, an iPad and an Android tablet, for the Devices tab's screenshots. `-devices-fixture secondary` makes the
/// iPad primary, and `no-primary` leaves none. Debug only.
enum DevicesFixture {
    static func devices(now: Date, currentId: String) -> [DeviceView] {
        let state = LaunchOptions.devicesFixture
        func ago(_ seconds: TimeInterval) -> Date { now.addingTimeInterval(-seconds) }
        func at(_ lat: Double, _ lng: Double, _ seconds: TimeInterval, battery: Double, charging: Bool = false) -> LocationData {
            LocationData(lat: lat, lng: lng, accuracy: 12, timestamp: (ago(seconds).timeIntervalSince1970 * 1000).rounded(), battery: battery,
                         batteryCharging: charging)
        }
        let phone = DeviceView(
            id: currentId, platform: .ios, formFactor: .phone, appVersion: "0.1.0", osVersion: "26.1", isPrimary: state == nil,
            isCurrent: true, lastSeenAt: ago(40), info: .init(name: "iPhone 17 Pro", model: "iPhone 17 Pro"),
            location: at(39.9526, -75.1652, 40, battery: 0.82), locationUpdatedAt: ago(40))
        let pad = DeviceView(
            id: "fixture-ipad", platform: .ios, formFactor: .tablet, appVersion: "0.1.0", osVersion: "26.1",
            isPrimary: state == "secondary", isCurrent: false, lastSeenAt: ago(state == "secondary" ? 26 * 3600 : 3 * 60),
            info: .init(name: "iPad Air 11-inch", model: "iPad Air 11-inch"),
            location: at(39.9612, -75.1720, 3 * 60, battery: 0.46, charging: true), locationUpdatedAt: ago(3 * 60))
        let tablet = DeviceView(
            id: "fixture-tablet", platform: .android, formFactor: .tablet, appVersion: "0.1.0", osVersion: "16", isPrimary: false,
            isCurrent: false, lastSeenAt: ago(5 * 3600), info: .init(name: "Sam's Galaxy Tab", model: "Samsung SM-X710"),
            location: at(39.9490, -75.1930, 5 * 3600, battery: 0.12), locationUpdatedAt: ago(5 * 3600))
        let pixel = DeviceView(
            id: "fixture-pixel", platform: .android, formFactor: .phone, appVersion: "0.1.0", osVersion: "16", isPrimary: false,
            isCurrent: false, lastSeenAt: ago(6 * 60), info: .init(name: "Sam's Pixel", model: "Google Pixel 9"),
            location: at(39.9440, -75.1560, 6 * 60, battery: 0.58), locationUpdatedAt: ago(6 * 60))
        return [phone, pad, pixel, tablet]
    }
}
#endif
