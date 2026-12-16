import AppKit
import ApplicationServices
import notify

/// A thin layer over the Accessibility API: find elements in a background app's windows and press them, with no pointer,
/// focus or activation.
struct Element: CustomStringConvertible {
    let ref: AXUIElement

    func attr<T>(_ name: String) -> T? {
        var value: AnyObject?
        guard AXUIElementCopyAttributeValue(ref, name as CFString, &value) == .success else { return nil }
        return value as? T
    }

    var role: String { attr(kAXRoleAttribute) ?? "" }
    var subrole: String { attr(kAXSubroleAttribute) ?? "" }
    var title: String { attr(kAXTitleAttribute) ?? "" }
    var label: String { attr(kAXDescriptionAttribute) ?? "" }
    var identifier: String { attr("AXIdentifier") ?? "" }
    var help: String { attr(kAXHelpAttribute) ?? "" }
    var value: String {
        if let string: String = attr(kAXValueAttribute) { return string }
        if let number: NSNumber = attr(kAXValueAttribute) { return number.stringValue }
        return ""
    }
    var enabled: Bool { attr(kAXEnabledAttribute) ?? true }
    var selected: Bool { attr(kAXSelectedAttribute) ?? false }
    var children: [Element] { (attr(kAXChildrenAttribute) as [AXUIElement]? ?? []).map(Element.init) }
    var actions: [String] {
        var names: CFArray?
        AXUIElementCopyActionNames(ref, &names)
        return names as? [String] ?? []
    }

    var frame: CGRect {
        var origin = CGPoint.zero, size = CGSize.zero
        if let value: AXValue = attr(kAXPositionAttribute) { AXValueGetValue(value, .cgPoint, &origin) }
        if let value: AXValue = attr(kAXSizeAttribute) { AXValueGetValue(value, .cgSize, &size) }
        return CGRect(origin: origin, size: size)
    }

    /// Every name the element answers to, for matching.
    var names: [String] { [title, label, identifier, value, help].filter { !$0.isEmpty } }

    @discardableResult
    func perform(_ action: String = kAXPressAction) -> AXError { AXUIElementPerformAction(ref, action as CFString) }

    func set(_ name: String, _ value: AnyObject) -> AXError { AXUIElementSetAttributeValue(ref, name as CFString, value) }

    var description: String {
        let f = frame
        var parts = [role]
        if !subrole.isEmpty { parts.append("(\(subrole))") }
        if !title.isEmpty { parts.append("title=\"\(title)\"") }
        if !label.isEmpty { parts.append("label=\"\(label)\"") }
        if !identifier.isEmpty { parts.append("id=\"\(identifier)\"") }
        if !value.isEmpty { parts.append("value=\"\(value.prefix(40))\"") }
        if selected { parts.append("selected") }
        if !enabled { parts.append("disabled") }
        parts.append("[\(Int(f.minX)),\(Int(f.minY)) \(Int(f.width))x\(Int(f.height))]")
        return parts.joined(separator: " ")
    }

    func walk(depth: Int = 0, maxDepth: Int = 60, _ visit: (Element, Int) -> Bool) {
        guard visit(self, depth), depth < maxDepth else { return }
        for child in children { child.walk(depth: depth + 1, maxDepth: maxDepth, visit) }
    }
}

/// What to look for: a role and a name, either exact or contained (`~`), e.g. `AXButton:Close`, `~Charlotte`, `#id`.
struct Query: CustomStringConvertible {
    /// `Sidebar>…` searches only under the element labelled Sidebar; `!Sidebar>…` searches everywhere else.
    var scope: String?
    var outsideScope = false
    var role: String?
    var name: String
    var contains = false
    var identifier = false
    /// `…@2`: the second match in tree order.
    var index: Int?

    init(_ text: String) {
        var rest = Substring(text)
        if let at = rest.lastIndex(of: "@"), let n = Int(rest[rest.index(after: at)...]) {
            index = n
            rest = rest[..<at]
        }
        if let arrow = rest.firstIndex(of: ">") {
            var scope = rest[..<arrow]
            if scope.hasPrefix("!") { outsideScope = true; scope = scope.dropFirst() }
            self.scope = String(scope)
            rest = rest[rest.index(after: arrow)...]
        }
        if let colon = rest.firstIndex(of: ":"), rest[rest.startIndex].isUppercase, rest.hasPrefix("AX") {
            role = String(rest[..<colon])
            rest = rest[rest.index(after: colon)...]
        }
        if rest.hasPrefix("~") { contains = true; rest = rest.dropFirst() }
        if rest.hasPrefix("#") { identifier = true; rest = rest.dropFirst() }
        name = String(rest)
    }

    func matches(_ element: Element) -> Bool {
        if let role, element.role != role { return false }
        if name.isEmpty { return true }
        let candidates = identifier ? [element.identifier] : element.names
        return candidates.contains { contains ? $0.localizedCaseInsensitiveContains(name) : $0 == name }
    }

    var description: String { (index.map { "@\($0) " } ?? "") + (scope.map { (outsideScope ? "!" : "") + $0 + ">" } ?? "") + (role.map { $0 + ":" } ?? "") + (contains ? "~" : "") + (identifier ? "#" : "") + name }
}

struct App {
    let pid: pid_t
    var root: Element { Element(ref: AXUIElementCreateApplication(pid)) }

    init(pid: pid_t) {
        self.pid = pid
        AXUIElementSetMessagingTimeout(AXUIElementCreateApplication(pid), 5)
    }

    var windows: [Element] { root.attr(kAXWindowsAttribute).map { ($0 as [AXUIElement]).map(Element.init) } ?? [] }
    var mainWindow: Element? { windows.first { $0.subrole == "AXStandardWindow" } ?? windows.first }

    /// The map window: the one whose toolbar has the Show/Hide sidebar toggle. Settings has a sidebar list of its own,
    /// so the list alone would pick it, and closing "the other window" would close the map.
    var mapWindow: Element? {
        windows.first { window in
            var found = false
            window.walk(maxDepth: 6) { element, _ in
                if ["Show sidebar", "Hide sidebar"].contains(element.label) { found = true }
                return !found
            }
            return found
        }
    }

    /// Every window but the map's.
    var otherWindows: [Element] {
        let map = mapWindow
        return windows.filter { window in map.map { !CFEqual(window.ref, $0.ref) } ?? false }
    }

    func close(_ window: Element) {
        window.children.first { $0.subrole == "AXCloseButton" }?.perform()
    }

    func all(_ query: Query, in scope: Element? = nil) -> [Element] {
        var found: [Element] = []
        search(query, in: scope) { found.append($0); return true }
        return found
    }

    func first(_ query: Query, in scope: Element? = nil) -> Element? {
        if let index = query.index {
            let matches = all(query, in: scope)
            return matches.indices.contains(index - 1) ? matches[index - 1] : nil
        }
        var hit: Element?
        search(query, in: scope) { hit = $0; return false }
        return hit
    }

    /// Visits matches in tree order until `visit` answers false.
    private func search(_ query: Query, in scope: Element?, _ visit: (Element) -> Bool) {
        var roots = scope.map { [$0] } ?? windows
        if let name = query.scope, !query.outsideScope {
            var unscoped = query
            unscoped.scope = nil
            roots = roots.flatMap { root -> [Element] in
                var found: [Element] = []
                root.walk { element, _ in
                    if element.label == name { found.append(element); return false }
                    return true
                }
                return found
            }
        }
        var going = true
        for root in roots where going {
            root.walk { element, _ in
                guard going else { return false }
                if query.outsideScope, element.label == query.scope { return false }
                if query.matches(element) { going = visit(element); return false }
                return true
            }
        }
    }

    /// Polls until the query matches (or, with `gone`, stops matching); answers the seconds it took, or nil on timeout.
    /// The time is when the successful poll began, so the cost of walking the tree isn't counted.
    func wait(for query: Query, gone: Bool = false, timeout: TimeInterval, since start: Date = Date()) -> TimeInterval? {
        while true {
            let polled = Date()
            let found = first(query) != nil
            if found != gone { return max(0, polled.timeIntervalSince(start)) }
            if Date().timeIntervalSince(start) > timeout { return nil }
            CFRunLoopRunInMode(.defaultMode, 0.01, false)
        }
    }
}

extension App {

    /// Hands focus back the moment the app takes it, every 50 ms until the process exits, and reports which step did
    /// it. Hiding would be simpler, but a hidden app drops its toolbar from the accessibility tree.
    func guardBackground(step: @escaping @Sendable () -> String) {
        let pid = pid
        let timer = DispatchSource.makeTimerSource(queue: .global(qos: .userInteractive))
        timer.schedule(deadline: .now(), repeating: .milliseconds(50))
        timer.setEventHandler {
            guard App.frontmostPID() == pid else { App.previous = App.frontmostPID() ?? App.previous; return }
            App.yieldFocus()
            FileHandle.standardError.write(Data("WARNING the app came to the front during \(step()); focus returned\n".utf8))
        }
        timer.resume()
        Self.guards.append(timer)
    }

    /// The app that had focus before ours took it.
    nonisolated(unsafe) private static var previous: pid_t?

    private static func yieldFocus() {
        guard let previous, let app = NSRunningApplication(processIdentifier: previous) else { return }
        app.activate(options: [])
    }

    nonisolated(unsafe) private static var guards: [DispatchSourceTimer] = []

    /// The app that has keyboard focus, read live through accessibility: `NSWorkspace` only refreshes while a run loop
    /// spins, and the topmost window is ours whenever nothing covers it, active or not.
    static func frontmostPID() -> pid_t? {
        var focused: CFTypeRef?
        guard AXUIElementCopyAttributeValue(AXUIElementCreateSystemWide(), kAXFocusedApplicationAttribute as CFString, &focused) == .success,
              let focused else { return nil }
        var pid: pid_t = 0
        return AXUIElementGetPid(focused as! AXUIElement, &pid) == .success ? pid : nil
    }

    /// The suite must never take the screen: when the app comes forward anyway, focus goes straight back.
    func yieldIfFrontmost() -> Bool {
        guard App.frontmostPID() == pid else { return false }
        App.yieldFocus()
        return true
    }

    func menuBar() -> Element? { root.attr(kAXMenuBarAttribute).map { Element(ref: $0 as AXUIElement) } }
}

func dump(_ element: Element, maxDepth: Int = 60) {
    element.walk(maxDepth: maxDepth) { element, depth in
        print(String(repeating: "  ", count: depth) + element.description)
        return true
    }
}

extension App {
    /// The app's own hit test at the element's centre (`HitProbe`, a debug build launched with `-hit-probe YES`), read
    /// back from its stderr log.
    func probe(_ element: Element, log: String = ProcessInfo.processInfo.environment["MAC_E2E_APP_LOG"] ?? "/tmp/parchment-mac-e2e/app.log") -> String? {
        guard let window = windows.first(where: { $0.frame.contains(CGPoint(x: element.frame.midX, y: element.frame.midY)) }) else { return nil }
        let point = CGPoint(x: element.frame.midX - window.frame.minX, y: element.frame.midY - window.frame.minY)
        let before = (try? String(contentsOfFile: log, encoding: .utf8))?.count ?? 0
        var token: Int32 = 0
        notify_register_check("app.parchment.hit-probe", &token)
        notify_set_state(token, UInt64(max(0, point.x)) << 32 | UInt64(max(0, point.y)))
        notify_post("app.parchment.hit-probe")
        notify_cancel(token)
        let start = Date()
        while Date().timeIntervalSince(start) < 2 {
            if let text = try? String(contentsOfFile: log, encoding: .utf8), text.count > before,
               let line = text.dropFirst(before).split(separator: "\n").last(where: { $0.hasPrefix("HITPROBE") }) {
                return String(line.dropFirst("HITPROBE ".count))
            }
            usleep(20_000)
        }
        return nil
    }
}
