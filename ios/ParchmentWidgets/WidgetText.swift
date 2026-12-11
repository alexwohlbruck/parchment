import ParchmentKit
import SwiftUI

/// Text that keeps itself current without a timeline entry a minute.
enum WidgetText {
    /// "6 min" until a moment, ticking down on its own.
    static func minutes(until date: Date) -> Text {
        Text(.currentDate, format: .offset(to: date, allowedFields: [.hour, .minute], maxFieldCount: 2, sign: .never))
    }

    /// A message's words around its one live value, so "Leave in {duration}" can style the duration apart in any
    /// language's order.
    static func around(_ key: String, _ argument: String, _ args: [String: Any] = [:]) -> (before: String, after: String) {
        let marker = "\u{1}"
        let parts = t(key, args.merging([argument: marker]) { new, _ in new }).components(separatedBy: marker)
        return (parts.first?.trimmingCharacters(in: .whitespaces) ?? "", parts.dropFirst().joined().trimmingCharacters(in: .whitespaces))
    }

    static func time(_ date: Date) -> String {
        date.formatted(date: .omitted, time: .shortened)
    }
}
