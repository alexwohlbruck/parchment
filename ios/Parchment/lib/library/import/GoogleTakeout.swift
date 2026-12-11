import Foundation
import ParchmentKit

/// The web's lib/library/import/google-takeout.ts and takeout-files.ts: saved lists, starred places and labeled places
/// read from a Google Takeout export, ignoring anything else.
nonisolated enum GoogleTakeout {
    /// A file pulled out of a Takeout archive, or picked on its own.
    struct File: Equatable, Sendable {
        var path: String
        var text: String
    }

    private static func isReadable(_ path: String) -> Bool {
        ["csv", "json"].contains((path as NSString).pathExtension.lowercased())
    }

    struct UnreadableArchive: Error {}

    /// The CSV and JSON files in what the user picked: Takeout zips are opened, loose files read as they are.
    static func files(_ picked: [(name: String, data: Data)]) throws -> [File] {
        try picked.flatMap { name, data -> [File] in
            if (name as NSString).pathExtension.lowercased() == "zip" {
                guard ZipRead.isArchive(data) else { throw UnreadableArchive() }
                return ZipRead.entries(data, where: isReadable).map { File(path: $0.path, text: String(decoding: $0.data, as: UTF8.self)) }
            }
            return isReadable(name) ? [File(path: name, text: String(decoding: data, as: UTF8.self))] : []
        }
    }

    static func read(_ files: [File]) -> ImportSource {
        var source = ImportSource()
        for file in files {
            let name = fileName(file.path).lowercased()
            if name.hasSuffix(".csv") {
                if let list = readListCsv(file), !list.entries.isEmpty { source.lists.append(list) }
            } else if name.hasSuffix(".json") {
                readFeatureCollection(file, into: &source)
            }
        }
        return source
    }

    private static func fileName(_ path: String) -> String {
        path.split(separator: "/", omittingEmptySubsequences: false).last.map(String.init) ?? path
    }

    private static func withoutExtension(_ name: String) -> String {
        guard let dot = name.lastIndex(of: "."), dot != name.startIndex else { return name }
        return String(name[..<dot])
    }

    private static func text(_ value: JSONValue?) -> String? {
        value?.stringValue.flatMap(text)
    }

    private static func text(_ value: String?) -> String? {
        guard let trimmed = value?.trimmingCharacters(in: .whitespacesAndNewlines), !trimmed.isEmpty else { return nil }
        return trimmed
    }

    private static func applyLink(_ link: String?, to entry: inout ImportEntry) {
        guard let link else { return }
        let read = GoogleMapsUrl.read(link)
        if let cid = read.cid {
            entry.googleCid = cid
        } else if let lat = read.lat, let lng = read.lng {
            entry.lat = lat
            entry.lng = lng
            entry.pin = true
        }
    }

    /// A saved list, `Saved/<list name>.csv` with Title, Note and URL columns.
    private static func readListCsv(_ file: File) -> ImportList? {
        let content = file.text.hasPrefix("\u{FEFF}") ? String(file.text.dropFirst()) : file.text
        let rows = GeoRead.delimited(content)
        let header = rows.first?.map { $0.trimmingCharacters(in: .whitespacesAndNewlines).lowercased() } ?? []
        guard let title = header.firstIndex(of: "title"), let url = header.firstIndex(of: "url") else { return nil }
        let note = header.firstIndex(of: "note")
        let cell = { (row: [String], index: Int) in index < row.count ? text(row[index]) : nil }

        let entries = rows.dropFirst().enumerated().compactMap { index, row -> ImportEntry? in
            let name = cell(row, title), link = cell(row, url)
            guard name != nil || link != nil else { return nil }
            var entry = ImportEntry(key: "\(file.path)#\(index)", name: name ?? "", note: note.flatMap { cell(row, $0) })
            applyLink(link, to: &entry)
            return entry
        }
        return ImportList(key: file.path, name: withoutExtension(fileName(file.path)), kind: .list, entries: entries)
    }

    private static func point(_ feature: JSONValue) -> (lat: Double, lng: Double)? {
        let coordinates = feature["geometry"]?["coordinates"]?.arrayValue ?? []
        guard coordinates.count >= 2, let lng = coordinates[0].numberValue, let lat = coordinates[1].numberValue else { return nil }
        // Takeout writes 0,0 for a starred place it has no position for.
        return lat == 0 && lng == 0 ? nil : (lat, lng)
    }

    /// One starred place, in the current `location` shape or the older `Location` one.
    private static func readStarred(_ feature: JSONValue, key: String) -> ImportEntry? {
        let props = feature["properties"]
        let location = props?["location"] ?? props?["Location"]
        let link = text(props?["google_maps_url"]) ?? text(props?["Google Maps URL"])
        let address = text(location?["address"]) ?? text(location?["Address"])
        let name = text(location?["name"]) ?? text(location?["Business Name"]) ?? text(props?["Title"]) ?? address
        guard name != nil || link != nil else { return nil }
        var entry = ImportEntry(key: key, name: name ?? "", address: address, note: text(props?["Comment"]))
        applyLink(link, to: &entry)
        if let point = point(feature) {
            entry.lat = point.lat
            entry.lng = point.lng
        }
        return entry
    }

    private static func label(_ name: String) -> LabeledEntry.Label {
        switch name.lowercased() {
        case "home": .home
        case "work": .work
        default: .custom
        }
    }

    private static func isReview(_ props: [String: JSONValue]) -> Bool {
        props["five_star_rating_published"] != nil || props["review_text_published"] != nil || props["questions"] != nil
    }

    private static func readFeatureCollection(_ file: File, into source: inout ImportSource) {
        guard let parsed = try? JSONDecoder().decode(JSONValue.self, from: Data(file.text.utf8)),
              parsed["type"]?.stringValue == "FeatureCollection", let all = parsed["features"]?.arrayValue
        else { return }
        let features = all.filter { !isReview($0["properties"]?.objectValue ?? [:]) }
        guard !features.isEmpty else { return }

        let labeled = features.allSatisfy { feature in
            let props = feature["properties"]
            let link = props?["google_maps_url"]
            let hasLink = link != nil && link != .null && link != .string("") && link != .bool(false)
            return !hasLink && text(props?["name"]) != nil && text(props?["address"]) != nil
        }
        if labeled {
            for (index, feature) in features.enumerated() {
                guard let point = point(feature), let name = text(feature["properties"]?["name"]) else { continue }
                let entry = ImportEntry(key: "\(file.path)#\(index)", name: name, lat: point.lat, lng: point.lng,
                                        address: text(feature["properties"]?["address"]))
                source.labeled.append(LabeledEntry(entry: entry, label: label(name)))
            }
            return
        }

        let entries = features.enumerated().compactMap { readStarred($1, key: "\(file.path)#\($0)") }
        if !entries.isEmpty { source.lists.append(ImportList(key: file.path, name: "", kind: .starred, entries: entries)) }
    }
}
