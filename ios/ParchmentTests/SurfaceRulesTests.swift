import Foundation
import Testing

/// `docs/native/design/surfaces.md`: pages take their fills from `Surface`, never an opaque system background.
struct SurfaceRulesTests {
    private static let app = URL(fileURLWithPath: #filePath)
        .deletingLastPathComponent().deletingLastPathComponent()
        .appending(path: "Parchment")

    private static func sources() throws -> [(path: String, text: String)] {
        let files = FileManager.default.enumerator(at: app, includingPropertiesForKeys: nil)?
            .compactMap { $0 as? URL }.filter { $0.pathExtension == "swift" } ?? []
        return try files.map { url in
            (String(url.path.dropFirst(app.path.count + 1)), try String(contentsOf: url, encoding: .utf8))
        }
    }

    private static func isShared(_ path: String) -> Bool { path.hasPrefix("components/ui/") }

    @Test func opaqueBackgroundsOnlyInSharedComponents() throws {
        let opaque = /Color\((uiColor: )?\.(system|secondarySystem|tertiarySystem)(Grouped)?Background\)|UIColor\.(secondary|tertiary)?[sS]ystem(Grouped)?Background|\(\.background[,.)]|\.background\.secondary|\.(background|fill)\(Color\.white/
        let offenders = try Self.sources().filter { !Self.isShared($0.path) && $0.text.contains(opaque) }.map(\.path)
        #expect(offenders.isEmpty, "Use surfaceBackground, insetCard, groupedList or Color.knockout: \(offenders)")
    }

    @Test func sheetsKeepTheSystemBackground() throws {
        let offenders = try Self.sources().filter { !Self.isShared($0.path) && $0.text.contains(".presentationBackground(") }.map(\.path)
        #expect(offenders.isEmpty, "Sheets are glass below full height and opaque at full, as the system draws them: \(offenders)")
    }

    /// A sheet that sets its own detents draws opaque platters on glass, since only `sheetDetents` sets the surface.
    @Test func sheetsTakeTheirSurfaceFromTheirDetents() throws {
        let setters = ["components/sheet/SheetDetents.swift", "components/guidance/GuidanceSheet.swift", "components/shell/PublicLinkShell.swift"]
        let offenders = try Self.sources().filter { path, text in
            !setters.contains(path) && text.split(separator: "\n").enumerated().contains { index, line in
                line.contains(".presentationDetents(") && !line.contains("ActivityView(")
                    && !(index > 0 && text.split(separator: "\n")[index - 1].contains("ActivityView("))
            }
        }.map(\.path)
        #expect(offenders.isEmpty, "Use sheetDetents: \(offenders)")
    }

    @Test func barsUseTheScrollEdge() throws {
        let offenders = try Self.sources().filter { $0.text.contains(".background(.bar)") }.map(\.path)
        #expect(offenders.isEmpty, "Use safeAreaBar, which blurs under the bar instead of filling it: \(offenders)")
    }

    @Test func formsAreGrouped() throws {
        let form = /(^|[^A-Za-z])Form\s*\{/
        let offenders = try Self.sources().filter { !Self.isShared($0.path) && $0.text.contains(form) }.map(\.path)
        #expect(offenders.isEmpty, "Use GroupedForm: \(offenders)")
    }

    @Test func groupedListsUseTheSharedStyle() throws {
        let grouped = /\.listStyle\(\.(insetGrouped|grouped)\)/
        let offenders = try Self.sources()
            .filter { !Self.isShared($0.path) && $0.text.contains(grouped) && !$0.text.contains(".groupedList()") }
            .map(\.path)
        #expect(offenders.isEmpty, "Apply groupedList() and platterRows() to every grouped List: \(offenders)")
    }

    @Test func sectionedListsUseTheSharedStyle() throws {
        let plain = /\.listStyle\(\.plain\)/
        let header = /\}\s*header:|Section\("/
        let offenders = try Self.sources()
            .filter { !Self.isShared($0.path) && $0.text.contains(plain) && $0.text.contains(header) }
            .map(\.path)
        #expect(offenders.isEmpty, "Use sectionedList() for a plain List with section headers: \(offenders)")
    }

    @Test func plainListsSitOnTheSurface() throws {
        let plain = /\.listStyle\(\.plain\)/
        let offenders = try Self.sources()
            .filter { !Self.isShared($0.path) && ($0.text.contains(plain) || $0.text.contains(".sectionedList()")) && !$0.text.contains(".bareRows()") }
            .map(\.path)
        #expect(offenders.isEmpty, "Apply bareRows() to every plain List's rows: \(offenders)")
    }
}
