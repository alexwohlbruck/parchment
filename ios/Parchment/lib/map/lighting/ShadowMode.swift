/// When buildings cast shadows: the web's `ShadowMode` map setting.
nonisolated enum ShadowMode: String, CaseIterable, Sendable {
    case off, tilted, always

    static let `default` = ShadowMode.always
}
