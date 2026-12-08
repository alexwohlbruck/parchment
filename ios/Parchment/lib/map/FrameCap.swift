import Foundation

/// The most frames a second the map may draw, the same policy as Android's `mapFrameCap`. A finger on the map or a
/// camera flight gets the display's rate; guidance following and the puck, vehicles and landmarks animating on a still
/// camera get 60; Low Power Mode halves both.
enum FrameCap {
    /// The display's own rate, as `MLNMapViewPreferredFramesPerSecondMaximum`.
    static let displayRate = 0

    static func fps(moving: Bool, gesture: Bool, guiding: Bool, lowPower: Bool) -> Int {
        if lowPower { return gesture ? 60 : 30 }
        if gesture { return displayRate }
        if guiding { return 60 }
        return moving ? displayRate : 60
    }
}

/// How much the engine spends on shadows, terrain drapes, objects and landmarks (`renderQuality`): battery in Low Power
/// Mode, balanced on a device with under about 6 GB of memory or an iPhone older than the A15, high otherwise.
enum RenderTier: Equatable {
    case high, balanced, battery

    private static let roomyMemory: UInt64 = 5_500_000_000
    /// iPhone 13 (`iPhone14,x`) brought the A15.
    private static let firstA15Major = 14

    static func tier(lowPower: Bool, memory: UInt64, model: String) -> RenderTier {
        if lowPower { return .battery }
        return isOlderDevice(memory: memory, model: model) ? .balanced : .high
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
