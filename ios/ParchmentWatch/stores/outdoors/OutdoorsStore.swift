import CoreMotion
import Foundation
import Observation
import ParchmentKit

/// The map's look (31n) and the height the barometer reads, for the Outdoors map's bottom bar.
@Observable
final class OutdoorsStore {
    static let shared = OutdoorsStore()

    private static let styleKey = "watch.map.style"

    /// What the user chose in the map's options.
    private(set) var chosen: WatchMapStyle
    /// Outdoors for the length of a trip, whatever was chosen.
    private(set) var tripStyle: WatchMapStyle?
    /// Metres above sea level, while a map wants it.
    private(set) var elevation: Double?

    var style: WatchMapStyle { tripStyle ?? chosen }

    @ObservationIgnored private let altimeter = CMAltimeter()
    @ObservationIgnored private var readers = 0
    @ObservationIgnored private var fixed = false

    init() {
        chosen = UserDefaults.standard.string(forKey: Self.styleKey).flatMap(WatchMapStyle.init) ?? .standard
        #if DEBUG
        let fixture = UserDefaults.standard.double(forKey: "watch-altitude")
        if fixture != 0 {
            elevation = fixture
            fixed = true
        }
        #endif
    }

    func choose(_ style: WatchMapStyle) {
        chosen = style
        tripStyle = nil
        UserDefaults.standard.set(style.rawValue, forKey: Self.styleKey)
        MapTileStore.shared.styleChanged()
    }

    func setTripStyle(_ style: WatchMapStyle?) {
        guard style != tripStyle else { return }
        tripStyle = style
        MapTileStore.shared.styleChanged()
    }

    /// Absolute altitude from the barometer, which the system keeps calibrated against GPS.
    func startElevation() {
        readers += 1
        guard readers == 1, !fixed, CMAltimeter.isAbsoluteAltitudeAvailable() else { return }
        altimeter.startAbsoluteAltitudeUpdates(to: .main) { [weak self] data, _ in
            guard let data else { return }
            MainActor.assumeIsolated { self?.elevation = data.altitude }
        }
    }

    func stopElevation() {
        readers = max(0, readers - 1)
        if readers == 0, !fixed { altimeter.stopAbsoluteAltitudeUpdates() }
    }
}
