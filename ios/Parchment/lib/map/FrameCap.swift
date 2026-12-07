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
