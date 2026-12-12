import SwiftUI

/// A phrase with a duration that counts down by itself ("Leave in 6 min"), from a string with a `{duration}`
/// placeholder; for widgets, which can't redraw every minute.
public struct CountdownText: View {
    let key: String
    let date: Date

    public init(_ key: String, to date: Date) {
        self.key = key
        self.date = date
    }

    public var body: some View {
        let parts = t(key).components(separatedBy: "{duration}")
        let minutes = Text(.currentDate, format: .offset(to: date, allowedFields: [.hour, .minute], maxFieldCount: 2, sign: .never))
        Text("\(parts.first ?? "")\(minutes)\(parts.dropFirst().first ?? "")")
    }
}
