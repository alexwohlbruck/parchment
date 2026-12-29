import CoreMotion
import Foundation
import ParchmentKit

/// The accelerometer, gyro and barometer for guidance (`position-source.ts`'s `devicemotion`), in the web's frame:
/// acceleration including gravity points up at rest, in m/s², and rotation rates are in deg/s.
nonisolated final class GuidanceMotionSource: @unchecked Sendable {
    private static let hz = 50.0
    private static let gravity = 9.80665

    var onSample: (@MainActor (MotionSample, Vec3) -> Void)?

    private let motion = CMMotionManager()
    private let altimeter = CMAltimeter()
    private let queue = OperationQueue()
    private var pressure: Double?

    init() {
        queue.maxConcurrentOperationCount = 1
    }

    func start() {
        stop()
        if CMAltimeter.isRelativeAltitudeAvailable() {
            altimeter.startRelativeAltitudeUpdates(to: queue) { [weak self] data, _ in
                if let kPa = data?.pressure.doubleValue { self?.pressure = kPa * 10 }
            }
        }
        guard motion.isDeviceMotionAvailable else { return }
        motion.deviceMotionUpdateInterval = 1 / Self.hz
        let epochOffset = Date().timeIntervalSince1970 - ProcessInfo.processInfo.systemUptime
        motion.startDeviceMotionUpdates(to: queue) { [weak self] data, _ in
            guard let self, let data else { return }
            let g = Self.gravity
            let a = Vec3(x: -(data.gravity.x + data.userAcceleration.x) * g,
                         y: -(data.gravity.y + data.userAcceleration.y) * g,
                         z: -(data.gravity.z + data.userAcceleration.z) * g)
            let r = data.rotationRate
            let degrees = 180 / Double.pi
            let sample = MotionSample(t: data.timestamp + epochOffset, accelWithGravity: a,
                                      rotationRate: Vec3(x: r.x * degrees, y: r.y * degrees, z: r.z * degrees), pressure: pressure)
            let user = data.userAcceleration
            let linear = Vec3(x: user.x * g, y: user.y * g, z: user.z * g)
            DispatchQueue.main.async { self.onSample?(sample, linear) }
        }
    }

    func stop() {
        motion.stopDeviceMotionUpdates()
        altimeter.stopRelativeAltitudeUpdates()
        pressure = nil
    }
}
