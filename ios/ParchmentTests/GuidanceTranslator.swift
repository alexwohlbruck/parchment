import Foundation
import Testing
#if canImport(Parchment)
@testable import Parchment
@testable import ParchmentKit
#else
@testable import GuidanceCore
#endif

/// The web's `translator` fixture: messages straight from the web's locale files, so phrase tests read real copy.
enum GuidanceTranslator {
    private static let i18n = URL(fileURLWithPath: #filePath).resolvingSymlinksInPath()
        .deletingLastPathComponent().appendingPathComponent("../../web/src/lib/i18n").standardized

    private static func messages(_ locale: String) -> JSONValue {
        let data = try! Data(contentsOf: i18n.appendingPathComponent("\(locale).json"))
        return try! JSONDecoder().decode(JSONValue.self, from: data)
    }

    private static let english = messages("en-US")
    private static let spanish = messages("es-ES")

    static var en: Translator { translator(english) }
    static var es: Translator { translator(spanish) }

    /// Unknown keys fail the test, as the web fixture throws on them.
    private static func translator(_ messages: JSONValue) -> Translator {
        { key, args in
            let value = key.split(separator: ".").reduce(Optional(messages)) { node, part in node?[String(part)] }
            guard let message = value?.stringValue else {
                Issue.record("Missing message \(key)")
                return key
            }
            return MessageFormat.format(message, named: args)
        }
    }
}
