import Foundation

/// `buildWsUrl`: the server with `http` swapped for `ws`, one trailing `/` dropped, then the ticket.
nonisolated enum RealtimeURL {
    static func build(server: String, ticket: String) -> URL? {
        var base = server
        if base.hasPrefix("http") { base = "ws" + base.dropFirst(4) }
        if base.hasSuffix("/") { base.removeLast() }
        return URL(string: "\(base)/realtime?ticket=\(encodeURIComponent(ticket))")
    }

    /// JavaScript's `encodeURIComponent`: everything but `A–Z a–z 0–9 - _ . ! ~ * ' ( )` is escaped.
    static func encodeURIComponent(_ text: String) -> String {
        let allowed = CharacterSet(charactersIn: "ABCDEFGHIJKLMNOPQRSTUVWXYZabcdefghijklmnopqrstuvwxyz0123456789-_.!~*'()")
        return text.addingPercentEncoding(withAllowedCharacters: allowed) ?? text
    }
}
