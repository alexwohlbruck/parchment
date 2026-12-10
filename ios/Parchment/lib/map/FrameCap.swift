import Foundation

/// Device thermal pressure, mapped from `ProcessInfo.ThermalState`.
enum ThermalTier: Equatable {
    case nominal, warm, hot

    static let sustainedWarmDuration: TimeInterval = 30

    init(_ state: ProcessInfo.ThermalState, warmDuration: TimeInterval = 0) {
        switch state {
        case .nominal: self = .nominal
        case .fair: self = warmDuration >= Self.sustainedWarmDuration ? .hot : .warm
        case .serious, .critical: self = .hot
        @unknown default: self = .warm
        }
    }
}

/// The most frames a second the map may draw, matching Android's `mapFrameCap`. A capable, cool device unlocks the
/// display's own rate during gestures and flights when heavy 3D terrain is off; 3D terrain caps at 60 to stay cool.
/// Low Power Mode or hot thermals hold 60 under a finger and 30 otherwise.
enum FrameCap {
    /// The display's own rate, as `MLNMapViewPreferredFramesPerSecondMaximum`.
    static let displayRate = 0

    static func fps(
        moving: Bool,
        gesture: Bool,
        guiding: Bool,
        lowPower: Bool,
        thermal: ThermalTier = .nominal,
        lowEnd: Bool = false,
        heavy3d: Bool = false
    ) -> Int {
        if lowPower || thermal == .hot { return gesture ? 60 : 30 }
        if thermal == .warm || lowEnd || heavy3d { return 60 }
        if !gesture && (guiding || !moving) { return 60 }
        return displayRate
    }

    static func placementInterval(quality: RenderTier, thermal: ThermalTier = .nominal) -> TimeInterval {
        if quality == .battery || thermal == .hot { return 0.25 }
        if thermal == .warm { return 0.20 }
        return 0.15
    }
}

/// How much the engine spends on shadows, terrain drapes, objects and landmarks (`renderQuality`): battery in Low Power
/// Mode or hot thermals, balanced when warm or on a device with under about 6 GB of memory or an iPhone older than A15.
enum RenderTier: Equatable {
    case high, balanced, battery

    private static let roomyMemory: UInt64 = 5_500_000_000
    /// iPhone 13 (`iPhone14,x`) brought the A15.
    private static let firstA15Major = 14

    static func tier(lowPower: Bool, memory: UInt64, model: String, thermal: ThermalTier = .nominal) -> RenderTier {
        if lowPower || thermal == .hot { return .battery }
        if thermal == .warm || isOlderDevice(memory: memory, model: model) { return .balanced }
        return .high
    }

    static func isOlderDevice(memory: UInt64, model: String) -> Bool {
        if memory < roomyMemory { return true }
        guard model.hasPrefix("iPhone"), let major = Int(model.dropFirst(6).prefix { $0.isNumber }) else { return false }
        return major < firstA15Major
    }

    /// The hardware model, `iPhone17,1`; the simulated one in the simulator.
    static var model: String {
        if let simulated = ProcessInfo.processInfo.environment["SIMULATOR_MODEL_IDENTIFIER"] { return simulated }
        var info = utsname()
        uname(&info)
        return withUnsafeBytes(of: &info.machine) { String(decoding: $0.prefix { $0 != 0 }, as: UTF8.self) }
    }
}
