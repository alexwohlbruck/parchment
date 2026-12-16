import AppKit
import ApplicationServices

/// One control: what to do, what must show (or go) afterwards, and how long that may take.
struct Step {
    enum Action {
        /// AXPress, as VoiceOver, Voice Control and Full Keyboard Access activate a control.
        case press(Query)
        /// Sets a field's text, as typing does.
        case type(Query, String)
        /// Checks every button, menu and switch in the window has a target a click can find.
        case audit
        /// Flips every switch under a scope, then flips it back, each within the budget.
        case flipAll(Query)
        /// A menu bar command by its menu's and item's titles; `*` names the app menu.
        case menu(String, String)
        /// Closes the frontmost window but the map's.
        case closeWindow
        /// Nothing; the step only checks the state.
        case none
    }

    let name: String
    let action: Action
    var expect: Query?
    var gone = false
    /// Whether the step opens a window of its own, such as Settings.
    var opensWindow = false
    /// A field whose value must come to contain a text.
    var value: (field: Query, text: String)?
    /// From the press until the first changed frame, ms.
    var feedback = Suite.feedbackBudget
    /// From the press until `expect` holds, ms.
    var budget = 1000

    static func press(_ name: String, _ target: String, expect: String? = nil, gone: Bool = false,
                      feedback: Int = Suite.feedbackBudget, budget: Int = 1000) -> Step {
        Step(name: name, action: .press(Query(target)), expect: expect.map(Query.init), gone: gone, feedback: feedback, budget: budget)
    }

    /// A page opening in the pane: its slide-in is the feedback.
    static func open(_ name: String, _ target: String, expect: String) -> Step {
        press(name, target, expect: expect, feedback: Suite.pageBudget)
    }

    static func press(_ name: String, _ target: String, value: (field: String, text: String)) -> Step {
        Step(name: name, action: .press(Query(target)), value: (Query(value.field), value.text))
    }

    static func type(_ name: String, _ field: String, _ text: String, expect: String) -> Step {
        Step(name: name, action: .type(Query(field), text), expect: Query(expect), feedback: Suite.pageBudget)
    }

    static func check(_ name: String, _ expect: String, budget: Int = 3000) -> Step {
        Step(name: name, action: .none, expect: Query(expect), budget: budget)
    }

    static func audit(_ name: String) -> Step { Step(name: "\(name) › targets", action: .audit, opensWindow: true) }

    static func flipAll(_ name: String, in scope: String) -> Step {
        Step(name: "\(name) › every switch", action: .flipAll(Query(scope)), opensWindow: true)
    }

    static func menu(_ name: String, _ menu: String, _ item: String, expect: String, opensWindow: Bool = false) -> Step {
        Step(name: name, action: .menu(menu, item), expect: Query(expect), opensWindow: opensWindow, feedback: Suite.pageBudget)
    }

    static func closeWindow(_ name: String) -> Step { Step(name: name, action: .closeWindow) }
}

final class CurrentStep: @unchecked Sendable {
    private let lock = NSLock()
    private var value = "setup"
    var name: String {
        get { lock.withLock { value } }
        set { lock.withLock { value = newValue } }
    }
}

struct Result {
    let step: Step
    var responded = true
    var pressMs: Int?
    /// The first frame that changed after the press.
    var frameMs: Int?
    /// When the expected state showed.
    var doneMs: Int?
    var newWindow = false
    var note: String?

    var passed: Bool {
        guard responded, !newWindow else { return false }
        if let doneMs, doneMs > step.budget { return false }
        if let frameMs, frameMs > step.feedback { return false }
        return true
    }
}

struct Suite {
    /// A press shows its feedback within this, ms. Measured through the Accessibility API, which itself takes 50–90 ms
    /// to deliver a press and see its frame.
    static let feedbackBudget = Int(ProcessInfo.processInfo.environment["MAC_E2E_FEEDBACK_MS"] ?? "") ?? 150
    /// A page sliding into the pane, or a sheet rising: SwiftUI builds the whole page before its first frame.
    static let pageBudget = Int(ProcessInfo.processInfo.environment["MAC_E2E_PAGE_MS"] ?? "") ?? 400
    /// A base map change reloads the map's style.
    static let styleBudget = 700
    /// The smallest target a click can reliably find: Catalyst's glyph-sized menus measured 25 × 5 and 13 × 12.
    static let minimumTarget = CGSize(width: 20, height: 12)

    let app: App
    let filter: String?

    /// Every main control, in an order where each step leaves the window where the next one starts. Menus aren't opened:
    /// a background app's menu still draws on screen, over whatever is in front.
    var steps: [Step] {
        [
            .check("Window ready", "Sidebar>AXButton:Directions", budget: 30_000),
            .audit("Sidebar"),

            // Search
            .type("Search › type", "AXTextField:Search", "Discovery Place", expect: "AXButton:~Discovery Place Science, 301"),
            .press("Search › Clear", "AXButton:Clear text", expect: "Sidebar>AXButton:Directions", feedback: Suite.pageBudget),

            // Sidebar pages
            .open("Sidebar › Directions", "Sidebar>AXButton:Directions", expect: "AXButton:Swap"),
            .audit("Directions"),
            .type("Directions › From", "!Sidebar>AXTextField:@2", "Discovery Place Science",
                  expect: "!Sidebar>AXButton:~Discovery Place Science, Museum"),
            .press("Directions › From suggestion", "!Sidebar>AXButton:~Discovery Place Science, Museum", expect: "AXTextField:~Discovery Place Science",
                   feedback: Suite.pageBudget),
            .type("Directions › To", "!Sidebar>AXTextField:@3", "Home", expect: "!Sidebar>AXButton:~At Home,"),
            .press("Directions › To suggestion", "!Sidebar>AXButton:~At Home,", expect: "!Sidebar>AXButton:~Walking,",
                   feedback: Suite.pageBudget, budget: 5000),
            .press("Directions › Walking", "AXButton:Walking", expect: "AXButton:Walking"),
            .press("Directions › Cycling", "AXButton:Cycling", expect: "AXButton:Cycling"),
            .press("Directions › Transit", "AXButton:Transit", expect: "AXButton:Transit"),
            .press("Directions › Driving", "AXButton:Driving", expect: "AXButton:Driving"),
            .press("Directions › All modes", "AXButton:All modes", expect: "!Sidebar>AXButton:~Walking,", budget: 5000),
            .press("Directions › Swap", "AXButton:Swap", value: ("!Sidebar>AXTextField:@2", "At Home")),
            .open("Directions › route", "!Sidebar>AXButton:~Driving,", expect: "AXButton:Back"),
            .audit("Trip"),
            .press("Pane › Back", "AXButton:Back", expect: "AXButton:Swap", feedback: Suite.pageBudget),
            .press("Directions › Add stop", "AXButton:Add stop", expect: "!Sidebar>AXTextField:@4"),
            .press("Pane › Close", "!Sidebar>AXButton:Close", expect: "AXButton:Swap", gone: true, feedback: Suite.pageBudget),

            .open("Sidebar › Lookout", "Sidebar>AXButton:Lookout", expect: "!Sidebar>AXButton:Close"),
            .audit("Lookout"),
            .press("Lookout › Close", "!Sidebar>AXButton:Close", expect: "!Sidebar>AXButton:Close", gone: true, feedback: Suite.pageBudget),
            .open("Sidebar › Timeline", "Sidebar>AXButton:Timeline", expect: "!Sidebar>AXButton:Close"),
            .audit("Timeline"),
            .press("Timeline › Close", "!Sidebar>AXButton:Close", expect: "!Sidebar>AXButton:Close", gone: true, feedback: Suite.pageBudget),
            .open("Sidebar › Offline maps", "Sidebar>AXButton:Offline maps", expect: "!Sidebar>AXButton:Close"),
            .audit("Offline maps"),
            .press("Offline maps › Close", "!Sidebar>AXButton:Close", expect: "!Sidebar>AXButton:Close", gone: true, feedback: Suite.pageBudget),

            // Library
            .open("Sidebar › Collections", "Sidebar>AXButton:Collections", expect: "AXButton:~Collections, "),
            .audit("Collections"),
            .open("Collections › open", "!Sidebar>AXButton:~Coffee to try", expect: "AXButton:Back"),
            .press("Collection › Back", "AXButton:Back", expect: "!Sidebar>AXButton:~Coffee to try", feedback: Suite.pageBudget),
            .press("Library › Routes tab", "AXButton:~Routes, ", expect: "!Sidebar>AXButton:~Back way uptown", feedback: Suite.pageBudget),
            .audit("Routes"),
            .open("Routes › open", "!Sidebar>AXButton:~Back way uptown", expect: "AXButton:Back"),
            .press("Route › Back", "AXButton:Back", expect: "!Sidebar>AXButton:~Back way uptown", feedback: Suite.pageBudget),
            .press("Library › Trips tab", "AXButton:~Trips, ", expect: "AXButton:~Trips, ", feedback: Suite.pageBudget),
            .audit("Trips"),
            .press("Library › Layers tab", "AXButton:~Layers, ", expect: "AXButton:Layer store", feedback: Suite.pageBudget),
            .audit("Layers"),
            .press("Library › Canvases tab", "AXButton:~Canvases, ", expect: "AXButton:New canvas", feedback: Suite.pageBudget),
            .audit("Canvases"),
            .press("Library › Close", "!Sidebar>AXButton:Close", expect: "AXButton:New canvas", gone: true, feedback: Suite.pageBudget),

            // A place card
            .open("Recents › place", "Sidebar>AXButton:~Discovery Place Science,", expect: "AXButton:Manage collections"),
            .audit("Place"),
            .press("Place › Save", "AXButton:Manage collections", expect: "AXButton:Done", feedback: Suite.pageBudget),
            .audit("Save sheet"),
            .press("Save › Done", "AXButton:Done", expect: "AXButton:Done", gone: true, feedback: Suite.pageBudget),
            .press("Place › Show more", "AXButton:Show more", expect: "AXButton:Show less"),
            .open("Place › Directions", "!Sidebar>AXButton:Directions", expect: "AXButton:Swap"),
            .press("Directions › Back", "AXButton:Back", expect: "AXButton:Manage collections", feedback: Suite.pageBudget),
            .press("Place › Close", "!Sidebar>AXButton:Close", expect: "AXButton:Manage collections", gone: true, feedback: Suite.pageBudget),

            // Map controls
            .audit("Map"),
            .press("Map › Zoom in", "AXButton:Zoom in", expect: "AXButton:Zoom in"),
            .press("Map › Zoom out", "AXButton:Zoom out", expect: "AXButton:Zoom out"),
            .press("Map › 3D", "AXButton:~in 3D", expect: "AXButton:~in 2D"),
            .press("Map › 2D", "AXButton:~in 2D", expect: "AXButton:~in 3D"),
            .press("Map › Layers", "!Sidebar>AXButton:Layers", expect: "AXRadioButton:Map", feedback: Suite.pageBudget),
            .audit("Layer selector"),
            .flipAll("Layer selector", in: "AXWindow:"),
            .press("Layer selector › Hybrid", "AXButton:~Hybrid", expect: "AXButton:~Hybrid", feedback: Suite.styleBudget),
            .press("Layer selector › Standard", "AXButton:~Standard", expect: "AXButton:~Standard", feedback: Suite.styleBudget),
            .press("Layer selector › Collections tab", "AXRadioButton:Collections", expect: "AXRadioButton:Collections"),
            .audit("Layer selector collections"),
            .press("Layer selector › Canvases tab", "AXRadioButton:Canvases", expect: "AXRadioButton:Canvases"),
            .press("Layer selector › Map tab", "AXRadioButton:Map", expect: "AXRadioButton:Map"),
            .press("Layer selector › Close", "AXButton:~Close", expect: "AXRadioButton:Map", gone: true, feedback: Suite.pageBudget),

            // Menu bar commands, as their shortcuts run them
            .menu("Go › Directions (⌘2)", "Go", "Directions", expect: "AXButton:Swap"),
            .menu("Go › Library (⌘3)", "Go", "Library", expect: "AXButton:~Collections, "),
            .menu("Go › Lookout (⌘4)", "Go", "Lookout", expect: "AXWindow:~Lookout"),
            .menu("Go › Timeline (⌘5)", "Go", "Timeline", expect: "!Sidebar>~Month"),
            .menu("Go › Offline maps (⌘6)", "Go", "Offline maps", expect: "!Sidebar>AXStaticText:~Offline maps"),
            .menu("Go › Dashboard (⌘1)", "Go", "Dashboard", expect: "AXWindow:Dashboard"),
            .menu("View › Zoom in (⌘+)", "View", "Zoom in", expect: "AXButton:Zoom in"),
            .menu("View › Zoom out (⌘-)", "View", "Zoom out", expect: "AXButton:Zoom out"),
            .menu("View › Layers (⇧⌘L)", "View", "Layers", expect: "AXRadioButton:Map"),
            .press("Layers › Close", "AXButton:~Close", expect: "AXRadioButton:Map", gone: true, feedback: Suite.pageBudget),

            // Settings, in a window of its own
            .menu("Settings (⌘,)", "*", "Settings", expect: "AXWindow:Account", opensWindow: true),
            .audit("Settings › Account"),
            Step(name: "Settings › Behavior", action: .press(Query("AXButton:~Behavior")), expect: Query("AXWindow:Behavior"), opensWindow: true),
            .audit("Settings › Behavior"),
            Step(name: "Settings › Navigation", action: .press(Query("AXButton:~Navigation")), expect: Query("AXWindow:Navigation"), opensWindow: true),
            .audit("Settings › Navigation"),
            Step(name: "Settings › Ask", action: .press(Query("AXButton:~Ask")), expect: Query("AXWindow:Ask"), opensWindow: true),
            .audit("Settings › Ask"),
            Step(name: "Settings › Connections", action: .press(Query("AXButton:~Connections")), expect: Query("AXWindow:Connections"), opensWindow: true),
            .audit("Settings › Connections"),
            Step(name: "Settings › Appearance", action: .press(Query("AXButton:~Appearance")), expect: Query("AXWindow:Appearance"), opensWindow: true),
            .audit("Settings › Appearance"),
            Step(name: "Settings › Integrations", action: .press(Query("AXButton:~Integrations")), expect: Query("AXWindow:Integrations"), opensWindow: true),
            .audit("Settings › Integrations"),
            Step(name: "Settings › System integrations", action: .press(Query("AXButton:~System integrations")), expect: Query("AXWindow:System integrations"), opensWindow: true),
            .audit("Settings › System integrations"),
            Step(name: "Settings › Users & Roles", action: .press(Query("AXButton:~Users & Roles")), expect: Query("AXWindow:Users & Roles"), opensWindow: true),
            .audit("Settings › Users & Roles"),
            Step(name: "Settings › Reports", action: .press(Query("AXButton:~Reports")), expect: Query("AXWindow:Reports"), opensWindow: true),
            .audit("Settings › Reports"),
            Step(name: "Settings › Developer", action: .press(Query("AXButton:Developer")), expect: Query("AXWindow:Developer"), opensWindow: true),
            .audit("Settings › Developer"),
            .closeWindow("Settings › Close window"),

            // About
            .press("Sidebar › About", "AXButton:About", expect: "AXStaticText:~Parchment Maps", feedback: Suite.pageBudget),
            .press("About › Close", "AXButton:Close", expect: "AXStaticText:~Parchment Maps", gone: true, feedback: Suite.pageBudget),
        ]
    }

    func run() -> Bool {
        var load = [Double](repeating: 0, count: 3)
        getloadavg(&load, 3)
        print(String(format: "Load average %.1f; timings run long on a busy Mac\n", load[0]))
        var results: [Result] = []
        let current = CurrentStep()
        app.guardBackground { current.name }
        let frames = FrameWatch.start(pid: app.pid)
        if frames == nil { print("No Screen Recording access: frame timing is off") }
        defer { frames?.stop() }
        for step in steps where filter.map({ step.name.localizedCaseInsensitiveContains($0) }) ?? true {
            current.name = step.name
            let result = perform(step, frames: frames)
            results.append(result)
            print(line(result))
            fflush(stdout)
            if app.yieldIfFrontmost() {
                print("ABORT \(step.name) brought the app to the front; focus was returned")
                return false
            }
            usleep(250_000)
        }
        let failed = results.filter { !$0.passed }
        print("\n\(results.count - failed.count)/\(results.count) passed")
        return failed.isEmpty
    }

    private func line(_ result: Result) -> String {
        func ms(_ value: Int?) -> String { (value.map { "\($0) ms" } ?? "—").padding(toLength: 8, withPad: " ", startingAt: 0) }
        return (result.passed ? "ok   " : "FAIL ") + result.step.name.padding(toLength: 36, withPad: " ", startingAt: 0)
            + "frame \(ms(result.frameMs)) done \(ms(result.doneMs)) press \(ms(result.pressMs))" + (result.note.map { " \($0)" } ?? "")
    }

    private func perform(_ step: Step, frames: FrameWatch?) -> Result {
        var result = attempt(step, frames: frames)
        if !step.opensWindow, app.windows.count > 1 {
            result.newWindow = true
            result.note = (result.note.map { $0 + "; " } ?? "") + "opened a new window"
            app.otherWindows.forEach(app.close)
            usleep(500_000)
        }
        return result
    }

    private func attempt(_ step: Step, frames: FrameWatch?) -> Result {
        var result = Result(step: step)
        let start: Date
        switch step.action {
        case .none:
            start = Date()
        case .audit:
            let small = audit()
            if !small.isEmpty {
                result.responded = false
                result.note = "too small to click: " + small.joined(separator: ", ")
            }
            return result
        case .press(let query):
            guard let target = app.first(query) else { return missing(query, result) }
            frames?.arm()
            start = Date()
            let error = target.perform()
            result.pressMs = Int(Date().timeIntervalSince(start) * 1000)
            if error != .success { result.responded = false; result.note = "AXPress failed (\(error.rawValue))"; return result }
        case .type(let query, let text):
            guard let field = app.first(query) else { return missing(query, result) }
            frames?.arm()
            start = Date()
            _ = field.set(kAXValueAttribute, text as CFString)
        case .flipAll(let scope):
            return flipAll(scope, result)
        case .menu(let menu, let title):
            guard let item = menuItem(menu, title) else { return missing(Query(title), result) }
            guard item.enabled else { result.responded = false; result.note = "\(menu) › \(title) is disabled"; return result }
            frames?.arm()
            start = Date()
            item.perform()
        case .closeWindow:
            guard let window = app.otherWindows.first else { result.responded = false; result.note = "no window to close"; return result }
            app.close(window)
            let deadline = Date().addingTimeInterval(3)
            while app.windows.count > 1, Date() < deadline { usleep(20_000) }
            if app.windows.count > 1 { result.responded = false; result.note = "the window stayed open" }
            return result
        }
        // The frames are the map window's; a step in another window is timed by its state alone.
        if case .none = step.action {} else if !step.opensWindow, let change = frames?.waitForChange(timeout: 2) {
            result.frameMs = max(0, Int(change.timeIntervalSince(start) * 1000))
        }
        if let value = step.value {
            let deadline = Date().addingTimeInterval(3)
            while app.first(value.field)?.value.contains(value.text) != true, Date() < deadline { usleep(20_000) }
            if app.first(value.field)?.value.contains(value.text) == true {
                result.doneMs = Int(Date().timeIntervalSince(start) * 1000)
            } else {
                result.responded = false
                result.note = "\(value.field) never read \(value.text)"
            }
        }
        guard let expect = step.expect else { return result }
        if let took = app.wait(for: expect, gone: step.gone, timeout: max(Double(step.budget) / 1000 * 3, 3), since: start) {
            result.doneMs = Int(took * 1000)
        } else {
            result.responded = false
            result.note = "\(step.gone ? "still shows" : "never showed") \(expect)"
        }
        return result
    }

    /// Each switch flips and flips back; the step fails on the first that doesn't, or doesn't within the budget.
    private func flipAll(_ scope: Query, _ result: Result) -> Result {
        var result = result
        guard let root = app.first(scope) else { return missing(scope, result) }
        var switches: [Element] = []
        root.walk { element, _ in
            if element.subrole == "AXSwitch" { switches.append(element) }
            return true
        }
        guard !switches.isEmpty else { result.responded = false; result.note = "no switches"; return result }
        var slowest = 0
        for toggle in switches {
            for _ in 0..<2 {
                let before = toggle.value
                let start = Date()
                toggle.perform()
                while toggle.value == before, Date().timeIntervalSince(start) < 2 { usleep(5_000) }
                let took = Int(Date().timeIntervalSince(start) * 1000)
                if toggle.value == before {
                    result.responded = false
                    result.note = "\(toggle.label) didn't flip"
                    return result
                }
                slowest = max(slowest, took)
            }
        }
        result.doneMs = slowest
        result.note = "\(switches.count) switches, slowest \(slowest) ms"
        return result
    }

    private func menuItem(_ menu: String, _ title: String) -> Element? {
        guard let bar = app.menuBar() else { return nil }
        let tops = bar.children
        let top = menu == "*" ? (tops.count > 1 ? tops[1] : nil) : tops.first { $0.title == menu }
        return top?.children.flatMap(\.children).first { $0.title == title }
    }

    private func missing(_ query: Query, _ result: Result) -> Result {
        var result = result
        result.responded = false
        result.note = "\(query) not found"
        return result
    }

    /// Every control in the open window (Settings, else the map's) smaller than a click can reliably find, except the window's own buttons and
    /// the search field's system clear button.
    private func audit() -> [String] {
        guard let window = app.otherWindows.first ?? app.mapWindow else { return ["no window"] }
        var small: [String] = []
        let roles: Set<String> = ["AXButton", "AXPopUpButton", "AXCheckBox", "AXMenuButton", "AXRadioButton"]
        let chrome: Set<String> = ["AXCloseButton", "AXMinimizeButton", "AXZoomButton", "AXFullScreenButton"]
        window.walk { element, _ in
            guard roles.contains(element.role), !chrome.contains(element.subrole), element.label != "Clear text" else { return true }
            let size = element.frame.size
            if size.width > 0, size.width < Self.minimumTarget.width || size.height < Self.minimumTarget.height {
                small.append("\(element.label.isEmpty ? element.title : element.label) \(Int(size.width))×\(Int(size.height))")
            }
            return true
        }
        return small
    }
}
