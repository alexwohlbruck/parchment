import AppKit
import ApplicationServices

func usage() -> Never {
    print("""
    usage: mac-e2e <pid> run [filter]            the end-to-end suite, or the steps whose names contain `filter`
           mac-e2e <pid> dump [query] [depth]    the AX tree, under the first match
           mac-e2e <pid> find <query>            every match, with its frame and actions
           mac-e2e <pid> press <query> [expect]  press, then time until `expect` shows
           mac-e2e <pid> type <query> <text>     set a field's text
           mac-e2e <pid> menu <menu> <item> [expect]   run a menu bar command
           mac-e2e <pid> menus                   the menu bar, with shortcuts
           mac-e2e <pid> frames <query>          press, then each frame's change for a second
           mac-e2e <pid> ping <query>            press, then how long the main thread takes to answer
           mac-e2e <pid> resize [steps]          drag the map window's size at 60 Hz; step and frame times
           mac-e2e <pid> probe <query>           what UIKit's hit test reaches at the element's centre (-hit-probe)
           mac-e2e <pid> windows | close-extra | front
    Queries: [Scope>][!Scope>][AXRole:][~]name[@n]  e.g. Sidebar>AXButton:Directions, AXButton:~Discovery, #xmark
    """)
    exit(2)
}

let args = Array(CommandLine.arguments.dropFirst())
guard args.count >= 2, let pid = pid_t(args[0]) else { usage() }
guard AXIsProcessTrusted() else {
    print("This process needs Accessibility access (System Settings › Privacy & Security › Accessibility).")
    exit(2)
}
// ScreenCaptureKit needs a connection to the window server.
_ = NSApplication.shared
let app = App(pid: pid)

switch args[1] {
case "dump":
    let scope = args.count > 2 && !args[2].isEmpty ? app.first(Query(args[2])) : app.mainWindow
    guard let scope else { print("not found"); exit(1) }
    dump(scope, maxDepth: args.count > 3 ? Int(args[3]) ?? 60 : 60)
case "find":
    guard args.count > 2 else { usage() }
    for element in app.all(Query(args[2])) { print(element, element.actions) }
case "press":
    guard args.count > 2, let target = app.first(Query(args[2])) else { print("not found"); exit(1) }
    let start = Date()
    let result = target.perform()
    let pressed = Date().timeIntervalSince(start)
    print("press \(result == .success ? "ok" : "failed (\(result.rawValue))") in \(Int(pressed * 1000)) ms")
    if args.count > 3 {
        let budget = args.count > 4 ? (Double(args[4]) ?? 1000) / 1000 : 1
        let took = app.wait(for: Query(args[3]), timeout: max(budget, 5), since: start)
        print(took.map { "\(args[3]) after \(Int($0 * 1000)) ms" } ?? "\(args[3]) never appeared")
    }
case "probe":
    guard args.count > 2 else { usage() }
    for element in app.all(Query(args[2])) {
        print(element)
        print("  → \(app.probe(element) ?? "no answer")")
    }
case "ping":
    // Presses, then times how soon the main thread answers a trivial query: a blocked main thread answers late.
    guard args.count > 2, let target = app.first(Query(args[2])), let window = app.mainWindow else { print("not found"); exit(1) }
    let start = Date()
    target.perform()
    var gaps: [Int] = []
    var last = Date()
    while Date().timeIntervalSince(start) < 1 {
        _ = window.title
        let now = Date()
        gaps.append(Int(now.timeIntervalSince(last) * 1000))
        last = now
    }
    print("press→first answer \(gaps.first ?? -1) ms, longest gap \(gaps.max() ?? -1) ms over \(gaps.count) queries")
case "frames":
    // Presses, then prints each frame's change against the picture before it for a second.
    guard args.count > 2, let target = app.first(Query(args[2])), let frames = FrameWatch.start(pid: pid) else { print("not found"); exit(1) }
    frames.arm()
    let start = Date()
    target.perform()
    usleep(1_000_000)
    for (time, differing) in frames.timeline { print("\(Int(time.timeIntervalSince(start) * 1000)) ms  \(differing) px") }
    frames.stop()
case "type":
    guard args.count > 3, let field = app.first(Query(args[2])) else { print("not found"); exit(1) }
    print("focus \(field.set(kAXFocusedAttribute, kCFBooleanTrue).rawValue) value \(field.set(kAXValueAttribute, args[3] as CFString).rawValue)")
case "front":
    print(App.frontmostPID().map { "\($0)\($0 == pid ? " (this app)" : "")" } ?? "none")
case "menu":
    guard args.count > 3, let bar = app.menuBar(),
          let top = bar.children.first(where: { $0.title == args[2] }),
          let item = top.children.flatMap(\.children).first(where: { $0.title == args[3] })
    else { print("not found"); exit(1) }
    let start = Date()
    print("press \(item.perform().rawValue) in \(Int(Date().timeIntervalSince(start) * 1000)) ms")
    if args.count > 4 { print(app.wait(for: Query(args[4]), timeout: 3, since: start).map { "\(args[4]) after \(Int($0 * 1000)) ms" } ?? "never") }
case "menus":
    guard let bar = app.menuBar() else { print("no menu bar"); exit(1) }
    for top in bar.children {
        print(top.title)
        for menu in top.children { for item in menu.children where !item.title.isEmpty {
            let key: String = item.attr("AXMenuItemCmdChar") ?? ""
            let flags: Int = item.attr("AXMenuItemCmdModifiers") ?? 0
            // AX modifier bits: 1 shift, 2 option, 4 control, 8 no command.
            let mods = (flags & 4 != 0 ? "⌃" : "") + (flags & 2 != 0 ? "⌥" : "") + (flags & 1 != 0 ? "⇧" : "") + (flags & 8 != 0 ? "" : "⌘")
            print("   \(item.title)\(key.isEmpty ? "" : "  \(mods)\(key)")\(item.enabled ? "" : "  (disabled)")")
        } }
    }
case "windows":
    for window in app.windows { print(window) }
case "close-extra":
    app.otherWindows.forEach(app.close)
case "select":
    guard args.count > 2, let target = app.first(Query(args[2])) else { print("not found"); exit(1) }
    var row = target
    for _ in 0..<3 where row.role != "AXGroup" && row.role != "AXRow" {
        guard let parent: AXUIElement = row.attr(kAXParentAttribute) else { break }
        row = Element(ref: parent)
    }
    print("select \(row): \(row.set(kAXSelectedAttribute, kCFBooleanTrue).rawValue)")
case "resize":
    guard let report = ResizeRun(app: app, steps: args.count > 2 ? Int(args[2]) ?? 240 : 240).run() else { print("no map window"); exit(1) }
    print(report.description)
case "run":
    exit(Suite(app: app, filter: args.count > 2 ? args[2] : nil).run() ? 0 : 1)
default:
    usage()
}
