import ParchmentKit
import SwiftUI

/// The place's remaining OpenStreetMap tags, grouped, as `OsmTagsWidget.vue`, drawn as Details rows: each a caption
/// over its value. Tapping a value copies it.
struct OsmTagsWidget: View {
    let tags: [PlaceWidgetsModel.OsmTag]

    @Environment(\.locale) private var locale
    @Environment(\.copyText) private var copyText
    @Environment(\.openInApp) private var openInApp

    static func hasRows(_ tags: [PlaceWidgetsModel.OsmTag]) -> Bool {
        !groups(tags, locale: .current).isEmpty
    }

    private static func groups(_ tags: [PlaceWidgetsModel.OsmTag], locale: Locale) -> [OsmTagRows.Group] {
        OsmTagRows.groups(tags.map { ($0.key, $0.value) }, metric: AppStore.shared.unitSystem == .metric,
                          floors: AppStore.shared.floorNumbering, locale: locale)
    }

    var body: some View {
        let groups = Self.groups(tags, locale: locale)
        if !groups.isEmpty {
            PlaceSection {
                ForEach(groups) { group in
                    VStack(alignment: .leading, spacing: 6) {
                        if let caption = group.caption {
                            Text(verbatim: caption).font(.footnote.weight(.semibold)).foregroundStyle(.secondary)
                        }
                        ForEach(group.rows) { row($0) }
                    }
                    .frame(maxWidth: .infinity, alignment: .leading)
                }
            }
        }
    }

    private func row(_ row: OsmTagRows.Row) -> some View {
        Button {
            if let link = row.link {
                openInApp(link)
            } else {
                copyText(row.rawValue, t("place.osmTags.copiedMessage", ["label": row.label]))
            }
        } label: {
            VStack(alignment: .leading, spacing: 2) {
                Text(verbatim: row.label).font(.footnote).foregroundStyle(.secondary)
                Text(verbatim: row.text)
                    .foregroundStyle(row.link == nil ? AnyShapeStyle(.primary) : AnyShapeStyle(.tint))
                    .multilineTextAlignment(.leading)
            }
            .frame(maxWidth: .infinity, alignment: .leading)
            .padding(.leading, row.nested ? 12 : 0)
            .contentShape(.rect)
        }
        .buttonStyle(.plain)
    }
}
