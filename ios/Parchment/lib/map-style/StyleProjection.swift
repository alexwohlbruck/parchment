nonisolated enum MapProjection: String, Sendable {
    case globe, mercator

    /// The exported style carries no projection; like the web's `styleOptions`, every load adds one.
    func applied(to style: String) -> String {
        guard let brace = style.firstIndex(of: "{") else { return style }
        return style.replacingCharacters(
            in: brace...brace,
            with: #"{"projection":{"type":"\#(rawValue)"},"#
        )
    }
}
