import Foundation

/// `frequents.ts`: Home, Work and School have a fixed look and label; a custom frequent keeps its own name
/// with a fixed star. Anything else wears the place's own look.
nonisolated enum Frequents {
    struct Meta: Equatable, Sendable {
        var icon: String
        var labelKey: String
        var color: String
    }

    static let canonical: [FrequentType] = [.home, .work, .school]

    static func meta(_ type: FrequentType) -> Meta {
        switch type {
        case .home: Meta(icon: "Home", labelKey: "library.types.home", color: "cobalt")
        case .work: Meta(icon: "Briefcase", labelKey: "library.types.work", color: "iris")
        case .school: Meta(icon: "GraduationCap", labelKey: "library.types.school", color: "forest")
        case .custom: Meta(icon: "Star", labelKey: "library.types.custom", color: "amber")
        }
    }

    struct ChipMeta: Equatable, Sendable {
        var look: IconLook
        /// Set for the canonical types; translate it.
        var labelKey: String?
        /// Set otherwise.
        var title: String?
    }

    static func chipMeta(_ bookmark: Bookmark) -> ChipMeta {
        chipMeta(frequentType: bookmark.frequentType, name: bookmark.name, icon: bookmark.icon,
                 iconPack: bookmark.iconPack, iconColor: bookmark.iconColor)
    }

    static func chipMeta(frequentType: FrequentType?, name: String, icon: String, iconPack: IconPack, iconColor: String) -> ChipMeta {
        switch frequentType {
        case .home, .work, .school:
            let meta = meta(frequentType!)
            return ChipMeta(look: IconLook(icon: meta.icon, iconPack: .lucide, color: meta.color), labelKey: meta.labelKey)
        case .custom:
            let meta = meta(.custom)
            return ChipMeta(look: IconLook(icon: meta.icon, iconPack: .lucide, color: meta.color), title: name)
        case nil:
            return ChipMeta(look: IconLook(icon: icon, iconPack: iconPack, color: iconColor), title: name)
        }
    }

    /// `"osm/node/123"` → `["osm": "node/123"]`, splitting on the first slash (`deriveExternalIds`).
    static func deriveExternalIds(_ id: String) -> [String: String] {
        guard let slash = id.firstIndex(of: "/") else { return [:] }
        let provider = String(id[..<slash])
        let value = String(id[id.index(after: slash)...])
        guard !provider.isEmpty, !value.isEmpty else { return [:] }
        return [provider: value]
    }
}
