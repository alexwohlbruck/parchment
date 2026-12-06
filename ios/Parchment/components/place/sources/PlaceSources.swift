import SwiftUI

/// "Data from …" under everything, as `PlaceSources.vue`.
struct PlaceSources: View {
    let place: Place

    @Environment(\.openInApp) private var openInApp
    @Environment(\.displayScale) private var displayScale

    /// Named sources, de-duplicated by id.
    static func named(_ sources: [SourceReference]) -> [(name: String, url: URL?)] {
        var seen = Set<String>()
        return sources.compactMap { source in
            guard let name = source.name?.trimmingCharacters(in: .whitespaces), !name.isEmpty,
                  seen.insert(source.id ?? name).inserted
            else { return nil }
            return (name, SafeHref.url(source.url))
        }
    }

    var body: some View {
        let sources = Self.named(place.sources)
        if !sources.isEmpty {
            Text(attributed(sources))
                .font(.system(size: 12))
                .foregroundStyle(.secondary)
                .tint(.primary.opacity(0.8))
                .frame(maxWidth: .infinity, alignment: .leading)
                .padding(.horizontal, 14)
                .padding(.vertical, 10)
                .overlay(RoundedRectangle(cornerRadius: 8, style: .continuous).strokeBorder(.separator, lineWidth: 1 / displayScale))
                .environment(\.openURL, OpenURLAction { url in
                    openInApp(url)
                    return .handled
                })
        }
    }

    private func attributed(_ sources: [(name: String, url: URL?)]) -> AttributedString {
        var names = AttributedString()
        for (index, source) in sources.enumerated() {
            if index > 0 {
                names += AttributedString(index == sources.count - 1 ? " \(String(localized: "place.sources.and")) " : ", ")
            }
            var name = AttributedString(source.name)
            name.font = .system(size: 12, weight: .semibold)
            name.foregroundColor = .primary.opacity(0.8)
            name.link = source.url
            names += name
        }
        let marker = "\u{FFFC}"
        let template = AttributedString(String(localized: "place.sources.dataFrom \(marker)"))
        guard let range = template.range(of: marker) else { return names }
        var result = template
        result.replaceSubrange(range, with: names)
        return result
    }
}
