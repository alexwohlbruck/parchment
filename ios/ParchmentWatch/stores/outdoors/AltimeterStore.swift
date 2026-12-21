import CoreMotion
import Foundation
import Observation
import ParchmentKit

/// The height the barometer reads while Outdoors is open, for marking where you stand (31n).
@Observable
final class AltimeterStore {
    static let shared = AltimeterStore()

    /// Metres above sea level, while a screen wants it.
    private(set) var elevation: Double?

    @ObservationIgnored private let altimeter = CMAltimeter()
    @ObservationIgnored private var readers = 0
    @ObservationIgnored private var fixed = false

    init() {
        #if DEBUG
        let fixture = UserDefaults.standard.double(forKey: "watch-altitude")
        if fixture != 0 {
            elevation = fixture
            fixed = true
        }
        #endif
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
