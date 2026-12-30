import Foundation

/// Device thermal pressure, mapped from `ProcessInfo.ThermalState`. `.fair` stays warm however long it lasts: a phone
/// drawing street-level 3D sits there, and treating it as hot drops the map to battery quality while in use.
enum ThermalTier: Equatable {
    case nominal, warm, hot

    init(_ state: ProcessInfo.ThermalState) {
        switch state {
        case .nominal: self = .nominal
        case .fair: self = .warm
        case .serious, .critical: self = .hot
        @unknown default: self = .warm
        }
    }
}

/// The most frames a second the map may draw, matching Android's `mapFrameCap`. A capable, cool device unlocks the
/// display's own rate during gestures and flights when heavy 3D terrain is off; 3D terrain caps at 60 to stay cool.
/// Low Power Mode or hot thermals hold 60 under a finger and 30 otherwise. With a car screen connected, the phone's map
/// holds 30 whenever no finger is on it.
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
        heavy3d: Bool = false,
        carConnected: Bool = false
    ) -> Int {
        if lowPower || thermal == .hot { return gesture ? 60 : 30 }
        if carConnected && !gesture { return 30 }
        if thermal == .warm || lowEnd || heavy3d { return 60 }
        if !gesture && (guiding || !moving) { return 60 }
        return displayRate
    }

    /// The car screen's map (14h): never the display's rate, since head units run at 60 Hz or less and CarPlay encodes
    /// the frame as video. Following drops to 30 when warm, as does heavy 3D; Low Power Mode or hot thermals hold 30.
    static func carFps(gesture: Bool, guiding: Bool, lowPower: Bool, thermal: ThermalTier = .nominal, heavy3d: Bool = false) -> Int {
        if lowPower || thermal == .hot { return 30 }
        if thermal == .warm && ((guiding && !gesture) || heavy3d) { return 30 }
        return 60
    }

    /// The instrument cluster's and the Dashboard's small maps (14h-c): 30 while following, drawing only on change when
    /// still, whatever the heat.
    static let carSecondaryFps = 30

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

    /// The car screen's map: balanced at most, battery in Low Power Mode or hot thermals.
    static func car(lowPower: Bool, thermal: ThermalTier = .nominal) -> RenderTier {
        lowPower || thermal == .hot ? .battery : .balanced
    }

    /// The cluster's and the Dashboard's maps always draw at the battery tier.
    static let carSecondary = RenderTier.battery

    /// Multisample anti-aliasing at this tier, in samples per pixel (`antialiasingSampleCount`): 4 resolves in tile
    /// memory for little cost, and battery halves it.
    var antialiasingSamples: UInt { self == .battery ? 2 : 4 }

    /// One tier down, for the phone's map while a car screen draws too.
    var lowered: RenderTier { self == .high ? .balanced : .battery }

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
