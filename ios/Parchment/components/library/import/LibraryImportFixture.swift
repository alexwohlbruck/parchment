#if DEBUG
import Foundation
import ParchmentKit

/// `--settings-sheet import-reading|import-review|import-done`: the import held on one step for screenshots.
extension LibraryImportModel {
    func installFixture(_ name: String?) {
        let entries = { (key: String, names: [String]) in names.enumerated().map { ImportEntry(key: "\(key)#\($0)", name: $1) } }
        let lists = [
            ImportList(key: "want", name: "Want to go", kind: .list, entries: entries("want", ["Katz's Delicatessen", "Veselka", "Russ & Daughters", "Joe's Pizza", "Dropped pin"])),
            ImportList(key: "starred", name: "", kind: .starred, entries: entries("starred", ["Time Out Market", "Miradouro", "Pastéis de Belém"])),
            ImportList(key: "coffee", name: "Coffee in Lisbon", kind: .list, entries: entries("coffee", ["Fábrica", "Copenhagen Coffee Lab"])),
        ]
        let statuses: [ImportStatus] = [.matched, .guessed, .matched, .missing, .located]
        let resolved = lists.flatMap(\.entries).enumerated().map { index, entry in
            let status = statuses[index % statuses.count]
            return ResolvedCandidate(key: entry.key, status: status, place: status == .missing ? nil
                : ImportedPlace(externalIds: ["osm": "node/\(index)"], name: entry.name, lat: 40.72, lng: -73.99))
        }
        let labeled = [LabeledEntry(entry: ImportEntry(key: "home", name: "Home", lat: 35.22, lng: -80.84), label: .home)]
        switch name {
        case "import-reading": applyFixture(step: .reading, progress: Progress(done: 7, total: 10))
        case "import-review": applyFixture(step: .review, lists: lists, labeled: labeled, resolved: resolved)
        case "import-done":
            applyFixture(step: .done, lists: lists, resolved: resolved, result: Result(lists: 2, places: 7, alreadySaved: 1, notFound: 2, frequents: 1),
                         unmapped: [UnmappedPlace(id: "a", name: "Dropped pin", lat: 40.72, lng: -73.99),
                                    UnmappedPlace(id: "b", name: "Copenhagen Coffee Lab", lat: 38.71, lng: -9.14)])
        default: break
        }
    }
}
#endif
