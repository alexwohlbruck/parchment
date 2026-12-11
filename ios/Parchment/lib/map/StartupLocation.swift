/// What the map shows at launch, the web's `StartupLocation`.
nonisolated enum StartupLocation: String, CaseIterable, Sendable {
    case lastVisited, locateMe
    /// The web's From URL, kept when adopted but behaving as Last visited (11, open question 4).
    case urlParams

    static let offered: [StartupLocation] = [.lastVisited, .locateMe]

    var locatesAtLaunch: Bool { self == .locateMe }
}
