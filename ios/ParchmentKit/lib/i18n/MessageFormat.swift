import Foundation

/// vue-i18n 9's message syntax and default plural rule, so a web string formats the same in the app.
public nonisolated enum MessageFormat {
    public static func format(
        _ source: String,
        named: [String: Any] = [:],
        list: [Any] = [],
        count: Int? = nil,
        resolve: (String) -> String? = { _ in nil }
    ) -> String {
        guard let forms = parse(source) else { return source }
        let choice = pluralChoice(named: named, count: count)
        var named = named
        if count != nil {
            for key in ["count", "n"] where isFalsy(named[key]) { named[key] = choice }
        }
        return withoutActuallyEscaping(resolve) { resolve in
            evaluate(forms, Context(named: named, list: list, choice: choice, resolve: resolve), depth: 0)
        }
    }

    private enum Node {
        case text(String)
        case named(String)
        case list(Int)
        case literal(String)
        indirect case linked(modifier: String?, key: Node)
    }

    private struct Context {
        let named: [String: Any]
        let list: [Any]
        let choice: Double
        let resolve: (String) -> String?
    }

    private static let maxLinkDepth = 16

    // MARK: - Evaluation

    private static func evaluate(_ forms: [[Node]], _ context: Context, depth: Int) -> String {
        var form = forms[0]
        if forms.count > 1 {
            guard let index = pluralIndex(context.choice, forms.count), index < forms.count else { return "" }
            form = forms[index]
        }
        return form.map { render($0, context, depth: depth) }.joined()
    }

    private static func render(_ node: Node, _ context: Context, depth: Int) -> String {
        switch node {
        case .text(let text), .literal(let text):
            return text
        case .named(let name):
            return display(context.named[name])
        case .list(let index):
            return context.list.indices.contains(index) ? display(context.list[index]) : ""
        case .linked(let modifier, let key):
            let target = render(key, context, depth: depth)
            guard depth < maxLinkDepth, let raw = context.resolve(target), let forms = parse(raw) else { return "" }
            return apply(modifier, to: evaluate(forms, context, depth: depth + 1))
        }
    }

    private static func apply(_ modifier: String?, to text: String) -> String {
        switch modifier {
        case "upper": text.uppercased()
        case "lower": text.lowercased()
        case "capitalize": text.prefix(1).uppercased() + text.dropFirst()
        default: text
        }
    }

    private static func pluralChoice(named: [String: Any], count: Int?) -> Double {
        if let value = number(named["count"]) { return value }
        if let value = number(named["n"]) { return value }
        return count.map(Double.init) ?? -1
    }

    private static func pluralIndex(_ choice: Double, _ forms: Int) -> Int? {
        let choice = abs(choice)
        if forms == 2 { return choice == 0 || choice > 1 ? 1 : 0 }
        let index = choice == 0 ? 0 : min(choice, 2)
        return index == index.rounded() ? Int(index) : nil
    }

    private static func number(_ value: Any?) -> Double? {
        guard let number = value as? NSNumber, !isBoolean(number) else { return nil }
        return number.doubleValue
    }

    private static func isBoolean(_ number: NSNumber) -> Bool {
        CFGetTypeID(number) == CFBooleanGetTypeID()
    }

    private static func isFalsy(_ value: Any?) -> Bool {
        switch value {
        case nil, is NSNull: true
        case let text as String: text.isEmpty
        case let number as NSNumber: isBoolean(number) ? !number.boolValue : number.doubleValue == 0 || number.doubleValue.isNaN
        default: false
        }
    }

    private static func display(_ value: Any?) -> String {
        switch value {
        case nil, is NSNull: return ""
        case let text as String: return text
        case let number as NSNumber:
            if isBoolean(number) { return number.boolValue ? "true" : "false" }
            return jsNumber(number.doubleValue)
        case let value?: return String(describing: value)
        }
    }

    private static func jsNumber(_ value: Double) -> String {
        if value.isNaN { return "NaN" }
        if value.isInfinite { return value < 0 ? "-Infinity" : "Infinity" }
        if value == 0 { return "0" }
        if value == value.rounded(), abs(value) < 1e21 { return String(format: "%.0f", value) }
        return String(value)
    }

    // MARK: - Parsing

    private static func parse(_ source: String) -> [[Node]]? {
        var parser = Parser(Array(source.unicodeScalars))
        return parser.parse()
    }

    private struct Parser {
        let chars: [Unicode.Scalar]
        var i = 0

        init(_ chars: [Unicode.Scalar]) { self.chars = chars }

        var current: Unicode.Scalar? { i < chars.count ? chars[i] : nil }
        func peek(_ offset: Int) -> Unicode.Scalar? { i + offset < chars.count ? chars[i + offset] : nil }

        mutating func parse() -> [[Node]]? {
            var forms: [[Node]] = []
            var nodes: [Node] = []
            var text = ""
            func flush() {
                if !text.isEmpty { nodes.append(.text(text)) }
                text = ""
            }
            while let ch = current {
                switch ch {
                case "|":
                    while let last = text.unicodeScalars.last, isSpace(last) { text.unicodeScalars.removeLast() }
                    flush()
                    forms.append(nodes)
                    nodes = []
                    i += 1
                    skipSpaces()
                case "{":
                    flush()
                    guard let node = placeholder() else { return nil }
                    nodes.append(node)
                case "}":
                    return nil
                case "@":
                    flush()
                    guard let node = linked() else { return nil }
                    nodes.append(node)
                case "%" where peek(1) == "{":
                    i += 1
                default:
                    text.unicodeScalars.append(ch)
                    i += 1
                }
            }
            flush()
            forms.append(nodes)
            return forms
        }

        private mutating func placeholder(namedOnly: Bool = false) -> Node? {
            i += 1
            skipSpaces()
            guard let ch = current else { return nil }
            let node: Node
            if isIdentifierStart(ch) {
                node = .named(take(while: isNamedIdentifier))
            } else if namedOnly {
                return nil
            } else if isDigit(ch) || (ch == "-" && peek(1).map(isDigit) == true) {
                let sign = ch == "-" ? -1 : 1
                if ch == "-" { i += 1 }
                node = .list(sign * (Int(take(while: isDigit)) ?? 0))
            } else if ch == "'" {
                guard let literal = literal() else { return nil }
                node = .literal(literal)
            } else {
                return nil
            }
            skipSpaces()
            guard current == "}" else { return nil }
            i += 1
            return node
        }

        private mutating func literal() -> String? {
            i += 1
            var value = ""
            while let ch = current, ch != "'", ch != "\n" {
                i += 1
                guard ch == "\\" else {
                    value.unicodeScalars.append(ch)
                    continue
                }
                switch current {
                case "\\", "'":
                    value.unicodeScalars.append(current!)
                    i += 1
                case "u", "U":
                    let digits = current == "u" ? 4 : 6
                    i += 1
                    let hex = String(String.UnicodeScalarView(chars[i..<min(i + digits, chars.count)]))
                    guard hex.count == digits, hex.allSatisfy(\.isHexDigit),
                          let code = UInt32(hex, radix: 16), let scalar = Unicode.Scalar(code) else { return nil }
                    value.unicodeScalars.append(scalar)
                    i += digits
                default:
                    return nil
                }
            }
            guard current == "'" else { return nil }
            i += 1
            return value
        }

        private mutating func linked() -> Node? {
            i += 1
            var modifier: String?
            if current == "." {
                i += 1
                guard let ch = current, isIdentifierStart(ch) else { return nil }
                modifier = take(while: isIdentifier)
            }
            guard current == ":" else { return nil }
            i += 1
            if current == "{" {
                guard let key = placeholder(namedOnly: true) else { return nil }
                return .linked(modifier: modifier, key: key)
            }
            guard let first = current, !".:".unicodeScalars.contains(first) else { return nil }
            let key = take { !"{%@|() ".unicodeScalars.contains($0) }
            return key.isEmpty ? nil : .linked(modifier: modifier, key: .text(key))
        }

        private mutating func take(while predicate: (Unicode.Scalar) -> Bool) -> String {
            var out = ""
            while let ch = current, predicate(ch) {
                out.unicodeScalars.append(ch)
                i += 1
            }
            return out
        }

        private mutating func skipSpaces() {
            while let ch = current, isSpace(ch) { i += 1 }
        }
    }

    private static func isSpace(_ ch: Unicode.Scalar) -> Bool { ch == " " || ch == "\n" }
    private static func isDigit(_ ch: Unicode.Scalar) -> Bool { ("0"..."9").contains(ch) }
    private static func isIdentifierStart(_ ch: Unicode.Scalar) -> Bool {
        ("a"..."z").contains(ch) || ("A"..."Z").contains(ch) || ch == "_"
    }
    private static func isIdentifier(_ ch: Unicode.Scalar) -> Bool { isIdentifierStart(ch) || isDigit(ch) || ch == "$" }
    private static func isNamedIdentifier(_ ch: Unicode.Scalar) -> Bool { isIdentifier(ch) || ch == "-" }
}
